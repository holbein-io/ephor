# ADR-011: Jira connector for exporting decisions

## Status

Accepted - Implemented; the field values of the two real projects are still to be set

## Date

2026-12-19

## Context

ADR-009 requires triage decisions to be recorded as issues in ITSEC's Jira, and
remediations in a second, separate Jira. It left open whether Ephor supports Jira directly
or gets a generic webhook sink.

The ITSEC Jira is reached through an API gateway. Its OpenAPI description was compared
with the Jira REST calls of the existing `jira-mcp-server` client:

- It is the plain Jira Server / Data Center REST API v2, not an abstraction. The paths are
  the `/rest/api/2` resources with the prefix replaced by the gateway base URL, and 39 of
  the 40 paths the existing client calls are present.
- The gateway changes transport only: a different base URL, OAuth2 client credentials
  instead of a static token, an optional version header, and its own `429` quota response
  that must not be retried within the quota interval.
- The description carries no field information (`createIssueRequest` is an untyped
  object). Required and custom fields are only discoverable at runtime through
  `createmeta`.
- It lists the complete API including admin resources. Which operations a subscription
  may call is decided by the gateway, not by the description.

## Decision

Ephor gets a dedicated Jira connector. It is off by default and switched on by
configuration.

- **API**: Jira Server / Data Center REST v2.
- **Targets**: more than one can be configured, each for a kind of record (triage
  decisions, remediations), so the two Jira systems are two targets of one connector.
- **Transport is configuration**: the API root URL (so a gateway path works as well as
  `<jira>/rest/api/2`), the authentication mode (bearer token, basic, OAuth2 client
  credentials) and extra request headers.
- **Repeatable**: Ephor stores the issue key with the decision. An export creates the
  issue once and updates it when the decision changes. The Ephor decision id is written
  to the issue as an issue property, so the link can be recovered from the Jira side.
- **Fields**: project, issue type and constant field values are configuration per target.
- **Failure**: an export that fails does not block or undo the decision in Ephor. It is
  recorded and retried, except after a quota response.
- **Behind a small internal interface**, so a second kind of target can be added without
  touching triage code. Only the Jira implementation is built.

```yaml
ephor:
  export:
    dashboard-url: https://ephor.example.com
    jira:
      targets:
        itsec:
          records: triage-decisions, policies
          api-url: https://gateway.example.com/jira
          browse-url: https://jira.example.com/browse
          auth:
            mode: oauth2-client-credentials
            token-url: https://gateway.example.com/oauth2/token
            client-id: ephor
            client-secret: ${JIRA_ITSEC_CLIENT_SECRET}
          project: SEC
          issue-type: Vulnerability
        ops:
          records: remediations
          api-url: https://jira.example.com/rest/api/2
          auth:
            mode: bearer
            token: ${JIRA_OPS_TOKEN}
          project: OPS
          issue-type: Task
```

Targets are keyed by name, not listed, so that one target's values can come from several
places: the settings above from a file or the chart, a secret from an environment variable.
`dashboard-url` adds a link back to Ephor to every issue, and `browse-url` lets Ephor link
to the issue.

### What becomes an issue

| Record | Issue | Updated when |
|--------|-------|--------------|
| `triage-decisions` | One per vulnerability (CVE and package), created at its first decision in a triage session | A later decision on the same vulnerability; a remediation of it is verified or closed |
| `policies` | One per policy (ADR-013), not one per finding it decides | The policy is changed, disabled or deleted |
| `remediations` | One per remediation | It is verified gone by a scan, or closed by a new decision |

A status changed by hand on the finding page is not exported: it has no decision record
and no reason.

### What Ephor does in Jira

Create the issue, update summary and description when the record changes, and add a
comment that says what changed. Ephor does not move an issue through its workflow and does
not read issue status back.

Ephor builds summary and description. A target adds `labels` and `fields`, a map of
constant values for fields the project requires. They are sent when the issue is created
and not on updates, because a field may be missing from the project's edit screen.

### Export queue

A record is saved first and exported afterwards. Each record and target has one row in
`exports` with the issue key, the state (`pending`, `exported`, `failed`), the last error
and the comments still to send.

- A network error or a `5xx` is retried with growing delays, at most every six hours.
- A `429` stops the target until the interval the response states.
- Any other `4xx` marks the export `failed`. It points to configuration, so it waits for a
  retry by hand.
- Records decided before the connector was switched on are not exported by themselves.
  `POST /exports/backfill` queues them once.
- `POST /exports/{id}/retry` and `POST /exports/retry` queue failed exports again. Both and
  the backfill need the permission `MANAGE_ADMIN`.

A change made while an export is being sent is not lost: the row stays pending and is sent
again.

The calls are the ones `jira-mcp-server` uses: create issue, edit issue, add comment, set
issue property.

## Open questions

- The values each target needs in `fields`. They depend on the target projects.
- Workflow transitions and reading issue status back. Both are left out until needed.

## Out of scope

- **A generic webhook sink.** Possible later as a second target type for notifications. It
  cannot replace this connector, see Alternatives.
- **Jira Cloud.** It identifies users differently and prefers REST v3.
- **The Agile API** (boards, sprints, epics). The gateway does not expose it and the
  export does not need it.

## Consequences

**Positive**
- One connector covers the gateway, a directly reachable Jira and any other Jira Server
  installation.
- Easy to maintain and to switch off: without configuration Ephor makes no outbound call.
- The regulatory record is kept current by Ephor instead of by hand.

**Negative / risks**
- Ephor's second outbound dependency after the enrichment feeds (ADR-004), and the first
  that needs stored credentials.
- Jira projects differ in required fields and workflows, so each target needs its own
  mapping, and a change on the Jira side can break the export.
- Gateway quotas limit how fast a backlog of decisions can be exported.

## Alternatives considered

- **Generic webhook sink** - rejected: it is one-way, so it cannot find and update an
  existing issue; it cannot fetch and refresh an OAuth2 token; and it cannot map custom
  fields or move an issue through its workflow.
- **Keep the push outside Ephor** (a script or agent reading an export endpoint) -
  rejected: the record must stay current when a decision changes, which needs the
  decision and the issue key in one place.

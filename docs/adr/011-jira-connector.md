# ADR-011: Jira connector for exporting decisions

## Status

Accepted - Not implemented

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
- **Fields**: project, issue type and the field mapping are configuration per target.
- **Failure**: an export that fails does not block or undo the decision in Ephor. It is
  recorded and retried, except after a quota response.
- **Behind a small internal interface**, so a second kind of target can be added without
  touching triage code. Only the Jira implementation is built.

```yaml
ephor:
  export:
    jira:
      targets:
        - name: itsec
          records: triage-decisions
          api-url: https://gateway.example.com/jira
          auth: oauth2-client-credentials
          project: SEC
          issue-type: Vulnerability
        - name: remediation
          records: remediations
          api-url: https://jira.example.com/rest/api/2
          auth: bearer
          project: OPS
          issue-type: Task
```

The client code of `jira-mcp-server` is the starting point.

## Open questions

- The field mapping, and which decision changes move the issue through its workflow.
  Both depend on how the target projects are configured.
- Whether Ephor reads issue status back from Jira. "Verified gone by scan" (ADR-009) does
  not need it.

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

# ADR-013: Policies replace bulk plans

## Status

Accepted - Implemented

## Date

2026-12-20

## Context

ADR-010 decided that standing decisions (rules) and snooze replace bulk plans, and left
the data model and behaviour to a later ADR. This is that ADR.

A bulk plan belongs to one triage session, filters the findings prepared for that session
and is executed once. It does not apply to findings that appear later, so the same
reasoning is repeated by hand and thousands of low-priority findings never get a decision
(ADR-009).

Status is already stored per finding instance: one vulnerability in one container of one
workload. A decision that holds for some workloads and not for others therefore needs no
new concept. ADR-001 dropped the namespace filter from bulk plans because a bulk plan
acted on the vulnerability as a whole; a policy acts on instances, so the ambiguity is
gone.

## Decision

### One concept

A policy is a standing decision with three parts.

| Part | Content |
|------|---------|
| **Match** | Which finding instances it covers |
| **Effect** | `accepted_risk` or `false_positive`, with a mandatory reason |
| **Wake conditions** | Optional. Signals that end the decision for an instance |

A policy without wake conditions is a rule in the sense of ADR-010. A policy with them is
a snooze. A snooze on one finding is a policy that names one CVE; there is no second
mechanism.

### Match

All criteria that are set must hold. A criterion with several values holds if one of them
matches. At least one criterion is required.

| Criterion | Matches on |
|-----------|-----------|
| `cve_id` | Exact CVE or advisory IDs |
| `package_name` | Exact package names |
| `severity` | Severity levels |
| `tier` | Priority tiers (ADR-008) |
| `fix_available` | Whether a fixed version is known |
| `namespace` | Namespaces of the workload |
| `workload_labels` | Label key and value pairs; all listed pairs must be present |
| `image` | Image repository, without tag |

Values are exact. Patterns are not supported: a pattern is the easiest way to write a
policy that matches more than intended.

### Scope: instances, not vulnerabilities

A policy decides only the instances it matches. A CVE that runs in two namespaces and is
covered by a policy for one of them is decided there and stays open in the other; the
vulnerability shows as `mixed`. The other namespace may hold vendor services, where the
decision differs or has to come from the vendor.

A policy only touches instances with status `open`. It never changes an instance that is
resolved, triaged, or that carries an individual decision. An individual decision wins:
a status change by hand removes the policy from the instances it changes. Setting an
instance back to `open` by hand does not exempt it; the next evaluation applies the policy
again.

### Guardrail

A policy that does not name a CVE never covers a P0 or P1 instance. To decide a P0 or P1
finding by policy, the policy has to list its CVE ID.

With the default tiers P0 and P1 are the exploitable findings that have a fix. An
exploitable finding without a fix is P2 and is not held back: "accept every LOW finding
without a fix" covers a KEV-listed one unless the policy carries the wake condition
`kev_listed`.

The held-back tiers are a setting, `ephor.policies.guardrail-tier`
(`EPHOR_POLICIES_GUARDRAIL_TIER`), with the default `P1`. `P2` leaves a policy that names
no CVE only P3 findings; `P0` holds back P0 alone.

### The decision holds while the policy matches

This one rule covers wake-up, expiry and every other change:

> An instance decided by a policy stays decided only as long as that policy is enabled,
> not expired, still matches the instance, and none of its wake conditions is true.
> Otherwise the instance returns to `open`.

Wake conditions:

| Condition | True when |
|-----------|-----------|
| `kev_listed` | The CVE is in the CISA KEV catalog |
| `epss_at_least` | The EPSS probability is at or above the given value |
| `fix_available` | A fixed version is known |

A policy may also carry an expiry date.

Consequences of the rule:

- A finding accepted "until a fix exists" reopens by itself when the fix is published.
- A finding that rises to P0 or P1 leaves a policy that does not name its CVE.
- Disabling, deleting or narrowing a policy reopens what it no longer covers.
- A reopened instance is open like any other and can be decided individually or be
  matched by another policy.

If several policies match an open instance, the oldest one decides it. A decided instance
stays with its policy for as long as that policy covers it.

### Stored, not computed

When a policy applies, the instance gets the policy's effect as its status and a
reference to the policy. List and dashboard queries are unchanged, and "decided by policy
X" is a column, for the detail view and for the export (ADR-011).

Policies are evaluated with set-based statements, not row by row:

| Trigger | Evaluated |
|---------|-----------|
| Scan ingestion | The namespace that was ingested |
| KEV / EPSS refresh | Instances whose signals changed |
| Policy created, changed, enabled, disabled or deleted | That policy |
| Daily | Expiry dates |

A fixed version is learned from a scan. It reaches the instances in other namespaces at
their next scan, or at the daily evaluation.

After an evaluation that changed 1,000 instances or more, the table statistics are
refreshed (`ANALYZE`). Without it the next evaluation is planned on the numbers from
before the change and took 43 seconds instead of under 3 in the measurement below.

### Record

Creating, changing, disabling and deleting a policy is written to the audit log with the
author. The reason is part of the policy. Changing a policy's match or effect does not
rewrite history: the audit log keeps the earlier version.

Policy decisions are not copied into `triage_decisions`. That table stays the record of
individual decisions made in a session.

### API and permissions

| Method | Path | Purpose |
|--------|------|---------|
| `GET` | `/policies` | List, with the number of instances each one currently decides |
| `POST` | `/policies/preview` | Count what a policy would decide, and the matches the guardrail holds back, without saving |
| `POST` | `/policies` | Create |
| `GET` | `/policies/{id}` | One policy and what it decides |
| `PUT` | `/policies/{id}` | Replace; also enables and disables |
| `DELETE` | `/policies/{id}` | Delete |

Reading needs `VIEW_TRIAGE`. Writing needs a new permission, `MANAGE_POLICIES`, held by Lead
and Admin: a policy decides findings nobody looks at one by one, so it is not left to
every analyst.

### Dashboard

A Policies page: the list with match counts, a form that shows the preview before saving,
enable/disable and delete. The vulnerability detail names the policy that decided an
instance. ephor-tui follows after 1.0 with the inbox.

### Removal of bulk plans

The bulk plan endpoints, the `triage_bulk_plans` and `triage_bulk_operations` tables, and
the bulk step of the triage session are removed in the same release. Decisions that bulk
plans created are ordinary triage decisions and stay.

ADR-001 is superseded.

## Out of scope

- **`needs_remediation` as an effect.** A policy that opens a remediation for every future
  match would create issues by itself once the export exists (ADR-011).
- **The inbox and the change feed** (ADR-010). After 1.0.
- **Patterns and free expressions** in the match.
- **Policies in ephor-tui.** After 1.0.

## Consequences

**Positive**
- A decision is made once and applies to findings that appear later.
- The untriaged backlog gets a recorded decision with a named reason and author.
- An accepted finding returns by itself when the signal that made it acceptable changes.
- Namespace and label scope work, which bulk plans could not offer.

**Negative / risks**
- A broad policy hides findings. Mitigations: the guardrail, exact values only, the
  preview, the match count in the list, the audit log.
- Evaluation adds work to scan ingestion and to the enrichment refresh. Measured on
  300,000 instances in 2,000 workloads with five policies: creating or changing a policy
  takes 0.7 to 3.5 seconds (the largest decides 100,000 instances), and a scan ingestion
  with its evaluation 0.1 to 0.2 seconds.
- Wake conditions depend on fresh KEV and EPSS data (ADR-004). A stale feed delays the
  return of a finding.
- Bulk `needs_remediation` is dropped without a replacement. It was not in use.

## Alternatives considered

- **Compute the policy match at query time** - rejected: every list, count and dashboard
  query would need the policy logic, and the decision would not be a stored fact for the
  audit trail.
- **Apply a policy only when all instances of a CVE match** - rejected: one unrelated
  workload would block the decision everywhere, and the instances that do not match
  usually need a different decision.
- **A separate snooze on individual decisions** - rejected: a policy that names one CVE
  does the same with one mechanism.
- **Keep bulk plans next to policies** - rejected: two ways to decide many findings, one
  of which does not apply to later ones.

# ADR-010: An inbox, not an inventory

## Status

Accepted - Rules and snooze implemented (ADR-013); the inbox is not

## Date

2026-12-19

## Context

Every tool in this space, Ephor included, is a database of findings: it shows state,
thousands of rows, and expects someone to work through them. One security champion
cannot. ADR-004 and ADR-008 shrink the list that matters to a handful, but everything
below it stays untriaged, with no decision recorded (ADR-009).

Two things are missing:

- **A decision that outlives the finding it was made on.** A triage decision applies to
  one vulnerability. The same reasoning ("this package is not used in these workloads")
  has to be repeated for every new match. Bulk plans were meant to cover this and do not
  apply correctly.
- **A view of change.** What needs attention on a given day is what changed since the last
  look, not the full state.

## Decision

Ephor is modelled on a mail client for vulnerabilities.

| Concept | Meaning |
|---------|---------|
| **Inbox** | Only what changed since the triager last looked: a new P0/P1, a finding that moved up a tier, a fix that became available, a decision that expired |
| **Rules** | Standing decisions. "This CVE in this package is not affected in workloads matching these labels, because ..." applies to everything it matches, now and later |
| **Snooze** | Accept until a signal changes (KEV listing, EPSS jump, fix released), then the finding returns to the inbox by itself |
| **Forward** | Push the decision to the issue tracker (ADR-009) |
| **Archive** | Everything decided, individually or by rule |

Rules and snooze together are the monitoring policies that replace bulk plans
(ADR-001 is superseded once they ship).

### Every finding has a decision

A finding is either decided individually or covered by a rule, and the record says which
rule. The untriaged pile disappears by policy, not by labour. "Decided by rule X" is also
a stronger answer to a regulator than a backlog.

### The fix as the unit of work

Findings can be grouped by the action that closes them: "bump this base image, closes
300 findings in 12 workloads". That is one message to one team and one issue,
listing the vulnerabilities it covers.

### AI drafts, a human decides

For an inbox item, an LLM may draft the applicability reasoning from the workload context
Ephor holds (workload, namespace, labels, running image). The triager signs the decision.

The ai_sec_gate experiment is the reason for the limit: with structured outputs the
verdict is machine-readable every time, but about a third of outputs carried claims from
the model's memory instead of the record. The draft is therefore never applied
automatically, and the regulatory record needs a human decision in any case.

Drafts are evaluated against the triage decisions already recorded in production before
they are shown to anyone.

### Where it lives

The inbox is built for ephor-tui first. The model fits a keyboard-driven client better
than a page of tables.

## Out of scope

- **Automatic decisions by AI.** See above.
- **Code-level reachability.** Unchanged from ADR-004: Ephor claims "deployed and
  running", not "the vulnerable function is executed".
- **The data model and API** for rules, snooze triggers and the change feed. Each gets
  its own ADR when it is built. Rules and snooze: ADR-013.

## Consequences

**Positive**
- The daily workload is a handful of changes instead of a list of thousands.
- A decision is made once and keeps applying, including to findings that appear later.
- An accepted finding cannot be forgotten: the signal that made it acceptable is watched.
- Workload owners get one actionable message instead of a list of CVEs.

**Negative / risks**
- A rule that matches too broadly hides findings. Rules need a visible match count, an
  author, a reason and an audit trail, and must be reviewable.
- "Changed since last look" needs per-user state and a defined set of change events;
  today only the current state is modelled.
- Grouping by fix depends on `fixed_version` and image data being good enough to name one
  action. Where it is not, the finding stays an individual item.
- A snoozed finding relies on enrichment freshness (ADR-004); a stale feed delays its
  return.

## Alternatives considered

- **Fix bulk plans as they are** - rejected: they act once on a session's contents and do
  not apply to findings that appear later.
- **Triage the full list faster** (better filters, bulk select) - rejected: the list grows
  with every scan, and speed does not turn a backlog into a recorded decision.
- **Let the model decide low-priority findings** - rejected on the ai_sec_gate results.

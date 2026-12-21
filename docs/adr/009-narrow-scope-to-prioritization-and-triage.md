# ADR-009: Narrow Ephor to prioritization and triage

## Status

Accepted

## Date

2026-12-19

## Context

Ephor has run in production for most of a year. A review of how it is actually used:

- **One triager.** The security champion does the triage. Around ITSEC colleagues
  read the dashboard, and workload owners are contacted outside Ephor when a finding needs
  fixing.
- **Prioritization delivers.** The P0-P2 findings (ADR-004, ADR-008) are a handful, and they
  get triaged and tracked.
- **The rest is never triaged.** Thousands of P3 findings have no decision, because there
  are too many. This is the main remaining pain, and it comes from the problem domain, not
  from a technical defect.
- **Several features are never touched**: the package inventory, licenses, the SBOM
  explorer, escalations, SLAs. Remediations are mostly assigned back to the triager.

A look at the open-source landscape gives the same split. Tracking, inventory, licenses,
remediation workflow, SLAs and Jira export are what DefectDojo and Dependency-Track (with
sbom-operator for running images) have done for years. What was not found in any
open-source tool is the part that delivers here: running now x KEV x EPSS x fixable,
reduced to a short tiered list with a fast triage flow. DefectDojo documents KEV/EPSS
enrichment and its prioritization engine as Pro features.

The package search also does not answer the question it exists for ("where are we running
package X"). It matches `name LIKE '%x%'` over every `sbom_packages` row ever stored,
without the latest-SBOM and live-fleet scoping that ADR-007 added for unreported CVEs, and
it stops at the image reference instead of the workload. The same unbounded table makes
the search, the top-packages default tab and the license tab scan everything, and
`sbom_documents` has no retention.

## Decision

Ephor is the thin prioritization and triage layer. Tracking of the resulting work is
handed to systems that already do it (an issue tracker). Features outside that are removed, not
hidden behind flags; the git history keeps them.

| Area | Verdict | Why |
|------|---------|-----|
| Scan and workload ingestion, KEV/EPSS enrichment, P0-P3 tiers | Keep | This is the value |
| Vulnerability list and detail, comments, audit log | Keep | Daily use, and the regulatory trail |
| Triage sessions (prepare, decide) | Keep | In daily use, and the base of ephor-tui |
| Bulk plans | Replace | Become policies, see ADR-010 |
| Remediation, SLAs, remediation comments | Shrink | A decision, an external issue reference, and "verified gone by scan" |
| Escalations, My Items | Delete | A hand-off workflow with one triager |
| User directory and assignment to a user | Delete | The Jira ticket carries the assignee |
| Roles and permissions | Keep | Implemented with OIDC (ADR-012); unused roles cost nothing |
| Licenses, SBOM explorer, SBOM diff, top packages | Delete | No decision ever came from them |
| Package search, Unreported CVEs, package index | Delete | Not used |
| SBOM ingestion and storage | Keep, reduced | Audits ask for SBOMs; direct download only, with retention |

### Remediation

The issue tracker owns the work, the assignee and the deadline. Ephor keeps the decision,
the external issue reference, and the one thing only it can know: whether the finding is actually gone in the
next scan.

A remediation is `open`, `verified` once no container reports the finding any more, or
`closed` when a later triage decision on the finding replaces it. There is no status to set
by hand.

### Export of decisions

- ITSEC has a regulatory duty to document and track vulnerabilities, and the triage
  decision must be recorded in their Jira. Decisions are exported as issues, not as a
  report.
- Remediations go to a second, separate Jira system.
- The export is repeatable without creating duplicates and updates the issue when a
  decision changes.
- The export is done by a dedicated Jira connector, see ADR-011.

### SBOMs

Unreported CVEs (ADR-007) is not used and is removed, together with the package search
and the package index (`sbom_packages`) that only they need.

SBOM ingestion and storage stay. Security audits ask for the SBOM of an image, so it is
offered as a direct download from the vulnerability detail. Storage gets retention: one
SBOM per image, replaced when the content of the image changes, and deleted once no scan
has seen the image for 90 days (`ephor.sbom.retention-days`). There is no history per tag.

## Release plan

All of this ships as one major release, 1.0.0. Removals are not phased: nothing is
deprecated in one release and removed in a later one. A removal that needs a replacement
ships together with it.

Order of work within 1.0.0:

1. **Hardening**: OIDC authentication and the API work (authentication on scan ingest,
   tokens for non-browser clients).
2. **Removals with no dependency**: escalations, My Items, licenses, SBOM explorer, SBOM
   diff, top packages, SLAs.
3. **Policies** (ADR-010: rules and snooze), and the removal of bulk plans.
4. **Export** of triage decisions and remediations, and the remediation shrink.
5. **SBOMs**: removal of Unreported CVEs, package search and the package index;
   retention for stored SBOMs.

After 1.0.0, additive only: the change feed and inbox, grouping by fix, and AI drafts
(ADR-010), the last measured against past triage decisions.

release-please is configured with `bump-minor-pre-major`, so the release needs a
`Release-As: 1.0.0` commit footer.

## Open questions

- Notification settings and triage session metrics were not judged. The same usage test
  applies.
- Whether the web dashboard becomes a read-only view for ITSEC, with new write features
  built only in ephor-tui, so nothing is built twice.

## Consequences

**Positive**
- Roughly a third of the API services and three of seven dashboard pages go. Every removed
  endpoint is one that needs no authentication work and no ephor-tui counterpart.
- The slow SBOM queries disappear with the package index, and SBOM storage is bounded.
- The regulatory record lives where ITSEC needs it.

**Negative / risks**
- Installations that use escalations, SLAs or the license view lose them. There are no
  known users outside this organisation.
- The README and the website advertise features that are removed, and need updating with
  the release that removes them.
- Ephor depends on an external issue tracker for remediation tracking; without one
  configured, a remediation is only a decision.

## Alternatives considered

- **Replace Ephor with DefectDojo plus Trivy Operator and a tier script** - rejected: its
  data model (products, engagements, tests) fits clusters and namespaces awkwardly, the
  KEV/EPSS prioritization is not in the open-source edition, and it is a heavy system to
  operate for one triager.
- **Feature flags instead of deletion** - rejected: flagged code still has to be secured,
  migrated and tested.
- **Fix the unused features instead of cutting them** - rejected: none of them drove a
  decision in production, and other tools already do them well.

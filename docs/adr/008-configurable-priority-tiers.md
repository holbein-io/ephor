# ADR-008: Configurable priority tiers

## Status

Accepted - Implemented

## Date

2026-12-01

## Context

ADR-004 introduced the P0-P3 priority tiers as a fixed SQL `CASE`
(`PriorityTierSql.TIER_CASE`). The only knob is `ephor.enrichment.epss-threshold`
(default `0.10`):

| Tier | Rule today |
|------|------------|
| P0 | deployed AND KEV AND fixable |
| P1 | deployed AND (KEV OR EPSS >= threshold) AND fixable |
| P2 | deployed AND (KEV OR EPSS >= threshold), no fix |
| P3 | everything else |

Running it against live data exposed three limits that a single threshold cannot address:

1. **EPSS never reaches P0.** A fixable CVE at EPSS 0.95 sits in P1 next to one at 0.11.
   Teams that want "near-certain exploitation" treated like KEV have no way to say so.
2. **Severity is ignored entirely.** A deployed, fixable CVSS 9.8 with EPSS 0.02 is P3,
   indistinguishable from findings that are not running. Some security teams require
   critical-severity findings to be worked regardless of exploitation forecasts.
3. **Missing EPSS is silently zero.** `COALESCE(epss_score, 0)` pushes every GHSA-only
   finding to P3. That is a policy decision, but it is not visible or changeable.

Different organisations draw these lines differently, and the right EPSS cutoff depends on
remediation capacity - FIRST publishes no official threshold.

### Market practice

| Approach | Examples | Fit for Ephor |
|----------|----------|---------------|
| Blended numeric score | Snyk Priority Score, Tenable VPR, Qualys TruRisk, DefectDojo Pro | Rejected in ADR-004 (false precision, arbitrary weights) |
| Ordered decision tree | CISA SSVC (Exploitation, Automatable, Technical Impact -> Track / Track* / Attend / Act) | Closest to Ephor's discrete tiers |
| User-defined rules over fixed signals | DefectDojo Rules Engine, Dependency-Track policy conditions | The configurability model we need |

Practitioner consensus on the two exploitation signals: **KEV is a floor, not a factor.**
KEV is observed exploitation; EPSS is a forecast. A KEV entry should rank high regardless
of its EPSS score.

## Decision

Replace the hard-coded `CASE` with an **ordered, first-match-wins list of tier rules**,
loaded from configuration at startup and compiled into the same SQL `CASE` expression.

### Configuration model

```yaml
ephor:
  prioritization:
    epss-missing: treat-as-zero      # treat-as-zero | ignore-condition
    tiers:                           # evaluated top-down, first match wins
      - tier: P0
        when:
          all:
            - fixable: true
            - kev: true
      - tier: P1
        when:
          all:
            - fixable: true
            - any:
                - kev: true
                - epss-min: 0.10
      - tier: P2
        when:
          any:
            - kev: true
            - epss-min: 0.10
    # Anything not matched, and anything not deployed, is P3.
```

The rules above are the **shipped default** and reproduce ADR-004's tiers exactly.

An example of a stricter organisation's policy:

```yaml
    tiers:
      - tier: P0
        when:
          all:
            - fixable: true
            - any:
                - kev: true
                - epss-min: 0.70
      - tier: P1
        when:
          all:
            - fixable: true
            - any:
                - epss-min: 0.10
                - severity-min: CRITICAL
      - tier: P2
        when:
          any:
            - kev: true
            - epss-min: 0.10
```

### Rules

- **Fixed tier labels.** Tiers are `P0`, `P1`, `P2`, with `P3` as the implicit fallback.
  Only the conditions are configurable. The dashboard heatmap, tier badges and
  `namespacePriorityComparison` assume four tiers, and fixed labels keep tier meaning
  comparable across installations.
- **First match wins; no min/max ranges.** A tier's upper bound is implicitly "did not
  match a higher tier". Per-tier min/max bands would need gap and overlap validation and
  are harder to reason about when two bands interact.
- **Deployed is a precondition, not a condition.** A finding with no `open` or `triaged`
  instance is always P3. Ranking findings that are not running contradicts ADR-004's
  premise, so this is not configurable.
- **Combinators.** `all` (AND) and `any` (OR), nestable. Each `when` has exactly one
  top-level combinator or a single condition. Combining KEV and EPSS with `all` is allowed
  but demotes KEV-listed findings with low EPSS; the documentation calls this out.
- **Missing EPSS.** `epss-missing: treat-as-zero` (default, current behaviour) compares a
  null EPSS score or percentile as 0. `ignore-condition` makes `epss-min` and
  `epss-percentile-min` true when EPSS is null, so GHSA-only findings are judged on their
  other conditions.
  A global setting, not per-condition: per-condition overrides add a knob nobody has asked
  for.

### Condition vocabulary

A closed set. Each condition maps to a fixed SQL fragment with a bound parameter; no
user-supplied SQL or expression language reaches the database.

| Condition | Type | SQL (inside `GROUP BY v.id`) |
|-----------|------|------------------------------|
| `fixable` | boolean | `v.fixed_version IS NOT NULL` |
| `kev` | boolean | `v.kev_listed` |
| `epss-min` | 0.0-1.0 | `COALESCE(v.epss_score, 0) >= :tier_n`, or `(v.epss_score IS NULL OR v.epss_score >= :tier_n)` with `ignore-condition` |
| `epss-percentile-min` | 0.0-1.0 | as `epss-min`, on `v.epss_percentile` |
| `severity-min` | `CRITICAL`, `HIGH`, `MEDIUM`, `LOW` | `v.severity IN :tier_n` (the configured level and above) |
| `cvss-min` | 0.0-10.0 | `v.cvss_v3_score >= :tier_n` (null is false) |

`fixable: false` and `kev: false` are allowed and negate the condition.

`epss-percentile-min` is offered alongside `epss-min` because some teams think in "top N%",
but documented with the caveat that percentiles drift as the EPSS model and CVE population
change, while the score is a stable probability.

### Compilation and query changes

- The `PriorityTiers` bean validates the rules and compiles them once at startup into a
  `CASE` string plus named parameters (`:tier_0`, `:tier_1`, ...). The deployed
  precondition stays the first branch, as today. Changing rules requires a restart, the
  same as every other `ephor.*` property.
- The two tier queries in `VulnerabilityInstanceRepository` (`priorityTierTotals`,
  `namespacePriorityComparison`) are `@Query` annotations, which need compile-time
  constants. They move to `EntityManager` native queries, following the pattern
  `VulnerabilityRepositoryImpl.findVulnerabilitiesWithFilters` already uses for the list
  query (`VulnerabilityInstanceRepositoryImpl`).
- `PriorityTierSql` is deleted.

### Validation

Startup fails, with a message naming the offending rule, if:

- a tier label is not `P0`, `P1` or `P2`, or appears more than once;
- tiers are not in ascending order (`P1` before `P0`);
- a `when` block is empty, or a condition key is unknown;
- `epss-min` / `epss-percentile-min` is outside 0-1, or `cvss-min` outside 0-10.

A tier may be omitted (for example, no P2 rule), in which case nothing lands in it.

Failing fast is deliberate: a silently ignored typo in a security prioritisation policy is
worse than a pod that does not start.

### Backward compatibility

- With no `ephor.prioritization` block, the default rules apply and tiers are unchanged.
  A test asserts the default rules produce the same tier as ADR-004's `CASE` across a
  matrix of (deployed, fixable, KEV, EPSS, severity) inputs.
- `ephor.enrichment.epss-threshold` / `EPHOR_ENRICHMENT_EPSS_THRESHOLD` keeps working: if
  set and no custom `tiers` are configured, it replaces `0.10` in the default rules. If
  both are set, `tiers` wins and a startup warning says the threshold is ignored. The
  property is deprecated and removed in a later release.

### Helm

The chart configures the API through environment variables in a ConfigMap, which cannot
express a nested list readably. The chart adds an `api.prioritization` values block and
renders it with `toJson` into `SPRING_APPLICATION_JSON`
(`{"ephor":{"prioritization":...}}`), which Spring binds like any other property source.
No volume mount or extra profile is needed. When `api.prioritization` is empty the
variable is not set and the defaults apply.

### Visibility

The active rules are exposed read-only at `GET /dashboard/priority-rules` and shown in the
dashboard as the tooltip on tier badges, the priority heatmap and the worklist strip, so a
P1 can be explained without reading Helm values.

## Out of scope

- **Per-namespace rule sets.** Namespaces do not map cleanly to asset criticality (one
  namespace can host an internet-facing gateway and an internal batch job), separate rule
  lists drift apart, and tiers would need computing per instance instead of per CVE.
- **Asset context (criticality, internet exposure).** The intended future direction, in
  line with SSVC's mission-prevalence and exposure decision points, is to add asset
  conditions to the *same* rule list rather than separate rule sets. Workload labels are
  already ingested (`workload_labels`), so a condition such as
  `asset-label: { ephor.io/criticality: high }` needs no scanner change. Internet exposure
  needs the scanner to collect Ingress / LoadBalancer data first. Either one changes tier
  evaluation from per-CVE to per-instance and gets its own ADR.
- **SLAs / due dates per tier.** Real remediation deadlines depend on the asset
  (exposure, criticality) as much as on the CVE, so SLAs follow asset context, not this
  change.
- **Editing rules in the UI.** Would require DB storage, role checks and an audit trail.
  Configuration-as-code (Helm values in Git) already provides review and history.
- **SSVC-specific signals** (Automatable, Technical Impact). CISA Vulnrichment covers only
  part of the CVE corpus; revisit when coverage improves.

## Consequences

**Positive**
- Organisations can encode their own policy (EPSS reaching P0, severity floors, explicit
  handling of unenriched findings) without forking.
- Still discrete, explainable tiers, consistent with ADR-004's rejection of blended scores.
- Tier computation stays in SQL, so sorting, filtering and pagination keep working
  unchanged.
- Default behaviour is identical to today, so upgrades are invisible.

**Negative / risks**
- Tier counts are no longer comparable across installations or across a rule change; a
  dashboard trend line will jump when rules change. Rules are therefore logged at startup.
- Misconfigured rules can hide findings (for example, an `all` of KEV and a high EPSS
  threshold). Mitigated by documentation, the visible rule legend, and keeping the default
  conservative.
- Moving two repository queries from `@Query` to `EntityManager` adds a little code.

## Alternatives considered

- **Per-tier min/max EPSS bands** - rejected: overlap/gap validation, and bands do not
  compose with non-numeric signals such as KEV and fixable.
- **Expression language (SpEL, CEL)** - rejected: cannot be pushed into SQL, so sorting and
  pagination by tier would move into application memory; also an injection surface.
- **Blended numeric score with configurable weights** - rejected in ADR-004; making the
  weights configurable does not remove the false precision.
- **Storing rules in the database with a UI editor** - deferred; see Out of scope.
- **Per-namespace overrides** - deferred; see Out of scope.

package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.dto.policy.PolicyResponse;
import io.holbein.ephor.api.prioritization.PrioritizationProperties.Tier;
import io.holbein.ephor.api.prioritization.PriorityTiers;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Policy evaluation (ADR-013) as set-based statements. Every statement expects the aliases
 * {@code vi}, {@code v}, {@code c}, {@code w} and {@code p}.
 */
@Repository
@RequiredArgsConstructor
public class PolicyRepositoryImpl implements PolicyRepositoryCustom {

    private static final String INSTANCE_JOINS = """
            JOIN vulnerabilities v ON v.id = vi.vulnerability_id
            JOIN containers c ON c.id = vi.container_id
            JOIN workloads w ON w.id = c.workload_id
            """;

    // A policy that names no CVE never covers the guardrail tier or a higher one.
    private static final String GUARDRAIL = "(p.cve_ids IS NOT NULL OR (%s) > %d)";

    // %2$s is the guardrail. COALESCE keeps a NULL comparison from leaving an instance
    // neither covered nor reopened.
    private static final String COVERS = """
            COALESCE(p.enabled
                AND (p.expires_on IS NULL OR p.expires_on >= CURRENT_DATE)
                AND (p.cve_ids IS NULL OR v.cve_id = ANY(p.cve_ids))
                AND (p.package_names IS NULL OR v.package_name = ANY(p.package_names))
                AND (p.severities IS NULL OR v.severity = ANY(p.severities))
                AND (p.tiers IS NULL OR ('P' || (%1$s)) = ANY(p.tiers))
                AND (p.fix_available IS NULL OR p.fix_available = (v.fixed_version IS NOT NULL))
                AND (p.namespaces IS NULL OR w.namespace = ANY(p.namespaces))
                AND (p.images IS NULL OR c.image_name = ANY(p.images))
                AND (p.workload_labels IS NULL OR NOT EXISTS (
                    SELECT 1 FROM jsonb_each_text(p.workload_labels) wanted
                    WHERE NOT EXISTS (
                        SELECT 1 FROM workload_labels wl
                        WHERE wl.workload_id = w.id
                          AND wl.label_key = wanted.key AND wl.label_value = wanted.value)))
                AND %2$s
                AND NOT (p.wake_kev_listed AND v.kev_listed)
                AND NOT (p.wake_epss_at_least IS NOT NULL AND v.epss_score >= p.wake_epss_at_least)
                AND NOT (p.wake_fix_available AND v.fixed_version IS NOT NULL), false)
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Value("${ephor.policies.guardrail-tier:P1}")
    private Tier guardrailTier;

    private final PriorityTiers priorityTiers;

    @Override
    public int reopenUncovered(String namespace) {
        return scoped("""
                UPDATE vulnerability_instances vi
                SET status = 'open', policy_id = NULL, resolved_at = NULL
                FROM vulnerabilities v, containers c, workloads w, policies p
                WHERE v.id = vi.vulnerability_id AND c.id = vi.container_id AND w.id = c.workload_id
                  AND p.id = vi.policy_id
                  AND (vi.status <> p.effect OR NOT %s)
                  %s
                """, namespace).executeUpdate();
    }

    @Override
    public int applyToOpen(String namespace) {
        return scoped("""
                UPDATE vulnerability_instances target
                SET status = decided.effect, policy_id = decided.policy_id, resolved_at = CURRENT_TIMESTAMP
                FROM (
                    SELECT DISTINCT ON (vi.id) vi.id AS instance_id, p.id AS policy_id, p.effect
                    FROM vulnerability_instances vi
                    """ + INSTANCE_JOINS + """
                    JOIN policies p ON %s
                    WHERE vi.status = 'open' %s
                    ORDER BY vi.id, p.id) decided
                WHERE target.id = decided.instance_id AND target.status = 'open'
                """, namespace).executeUpdate();
    }

    @Override
    public int reopenDecidedBy(long policyId) {
        return entityManager.createNativeQuery("""
                        UPDATE vulnerability_instances
                        SET status = 'open', policy_id = NULL, resolved_at = NULL
                        WHERE policy_id = :policyId
                        """)
                .setParameter("policyId", policyId)
                .executeUpdate();
    }

    @Override
    public void refreshStatistics() {
        entityManager.createNativeQuery("ANALYZE vulnerability_instances").executeUpdate();
    }

    @Override
    public PolicyResponse.Preview coverageOfOpen(long policyId) {
        Query query = entityManager.createNativeQuery(("""
                SELECT COUNT(*) FILTER (WHERE allowed), COUNT(DISTINCT vulnerability_id) FILTER (WHERE allowed),
                       COUNT(DISTINCT workload_id) FILTER (WHERE allowed), COUNT(*) FILTER (WHERE NOT allowed)
                FROM (
                    SELECT v.id AS vulnerability_id, w.id AS workload_id, %s AS allowed
                    FROM vulnerability_instances vi
                    """ + INSTANCE_JOINS + """
                    JOIN policies p ON p.id = :policyId AND %s
                    WHERE vi.status = 'open') matched
                """).formatted(guardrail(), COVERS.formatted(priorityTiers.instanceCaseSql(), "true")));
        priorityTiers.bind(query);
        Object[] row = (Object[]) query.setParameter("policyId", policyId).getSingleResult();
        return new PolicyResponse.Preview(
                ((Number) row[0]).longValue(), ((Number) row[1]).longValue(), ((Number) row[2]).longValue(),
                ((Number) row[3]).longValue(),
                Arrays.stream(Tier.values()).limit(guardrailTier.ordinal() + 1L).map(Tier::name).toList());
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<Long, Long> decidedInstanceCounts() {
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT policy_id, COUNT(*) FROM vulnerability_instances
                WHERE policy_id IS NOT NULL GROUP BY policy_id
                """).getResultList();
        Map<Long, Long> counts = new LinkedHashMap<>();
        rows.forEach(row -> counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue()));
        return counts;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PolicyResponse.Decision> decisions(long policyId, int limit) {
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT vi.id, v.id AS vulnerability_id, v.cve_id, v.package_name, v.severity,
                               w.namespace, w.name AS workload, c.name AS container
                        FROM vulnerability_instances vi
                        """ + INSTANCE_JOINS + """
                        WHERE vi.policy_id = :policyId
                        ORDER BY w.namespace, w.name, c.name, v.cve_id
                        """)
                .setParameter("policyId", policyId)
                .setMaxResults(limit)
                .getResultList();
        return rows.stream()
                .map(row -> new PolicyResponse.Decision(
                        ((Number) row[0]).longValue(), ((Number) row[1]).longValue(),
                        (String) row[2], (String) row[3], (String) row[4],
                        (String) row[5], (String) row[6], (String) row[7]))
                .toList();
    }

    private Query scoped(String sql, String namespace) {
        Query query = entityManager.createNativeQuery(
                sql.formatted(covers(), namespace == null ? "" : "AND w.namespace = :namespace"));
        priorityTiers.bind(query);
        if (namespace != null) {
            query.setParameter("namespace", namespace);
        }
        return query;
    }

    private String covers() {
        return COVERS.formatted(priorityTiers.instanceCaseSql(), guardrail());
    }

    private String guardrail() {
        return GUARDRAIL.formatted(priorityTiers.instanceCaseSql(), guardrailTier.ordinal());
    }
}

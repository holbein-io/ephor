package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.ContainerData;
import io.holbein.ephor.api.dto.ScanIngestRequest;
import io.holbein.ephor.api.dto.WorkloadData;
import io.holbein.ephor.api.dto.policy.PolicyMatch;
import io.holbein.ephor.api.dto.policy.PolicyRequest;
import io.holbein.ephor.api.dto.policy.PolicyResponse;
import io.holbein.ephor.api.dto.policy.PolicyWake;
import io.holbein.ephor.api.dto.vulnerability.VulnerabilityData;
import io.holbein.ephor.api.entity.VulnerabilityInstance.InstanceStatus;
import io.holbein.ephor.api.entity.Workload;
import io.holbein.ephor.api.exception.ApiException;
import io.holbein.ephor.api.model.enums.PolicyEffect;
import io.holbein.ephor.api.model.enums.ScanStatus;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PolicyServiceTest extends BaseIntegrationTest {

    private static final String OPENSSL = "CVE-2025-0001";
    private static final String ZLIB = "CVE-2025-0002";

    @Autowired private PolicyService policyService;
    @Autowired private ScanIngestionService scanIngestionService;
    @Autowired private VulnerabilitiesService vulnerabilitiesService;
    @Autowired private PolicyRepository policyRepository;
    @Autowired private VulnerabilityInstanceRepository vulnerabilityInstanceRepository;
    @Autowired private ContainerRepository containerRepository;
    @Autowired private WorkloadRepository workloadRepository;
    @Autowired private ScanRepository scanRepository;
    @Autowired private VulnerabilityRepository vulnerabilityRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanUp();
        ingest("shop", Map.of("team", "web"), OPENSSL, ZLIB);
        ingest("vendor", Map.of("team", "external"), OPENSSL);
    }

    @AfterEach
    void cleanUp() {
        vulnerabilityInstanceRepository.deleteAll();
        policyRepository.deleteAll();
        containerRepository.deleteAll();
        workloadRepository.deleteAll();
        scanRepository.deleteAll();
        vulnerabilityRepository.deleteAll();
    }

    @Test
    void policy_decidesOnlyTheInstancesItMatches() {
        PolicyResponse policy = policyService.create(accept(match().cve(OPENSSL).namespace("shop")));

        assertThat(policy.decidedInstances()).isEqualTo(1);
        assertThat(status("shop", OPENSSL)).isEqualTo("accepted_risk");
        assertThat(status("vendor", OPENSSL)).isEqualTo("open");
        assertThat(status("shop", ZLIB)).isEqualTo("open");
        assertThat(vulnerabilitiesService.getVulnerabilityDetail(vulnerabilityId(OPENSSL)).status()).isEqualTo("mixed");
    }

    @Test
    void policy_leavesResolvedAndIndividuallyDecidedInstancesAlone() {
        jdbcTemplate.update("UPDATE vulnerability_instances SET status = 'resolved' WHERE id = ?",
                instanceId("shop", OPENSSL));
        jdbcTemplate.update("UPDATE vulnerability_instances SET status = 'false_positive' WHERE id = ?",
                instanceId("vendor", OPENSSL));

        PolicyResponse policy = policyService.create(accept(match().cve(OPENSSL)));

        assertThat(policy.decidedInstances()).isZero();
        assertThat(status("shop", OPENSSL)).isEqualTo("resolved");
        assertThat(status("vendor", OPENSSL)).isEqualTo("false_positive");
    }

    @Test
    void policy_appliesToFindingsThatAppearLater() {
        policyService.create(accept(match().cve(OPENSSL).labels(Map.of("team", "web"))));

        ingest("shop-staging", Map.of("team", "web", "stage", "staging"), OPENSSL);
        ingest("vendor-staging", Map.of("team", "external"), OPENSSL);

        assertThat(status("shop-staging", OPENSSL)).isEqualTo("accepted_risk");
        assertThat(status("vendor-staging", OPENSSL)).isEqualTo("open");
    }

    @Test
    void policyWithoutCve_neverCoversP0OrP1() {
        jdbcTemplate.update("UPDATE vulnerabilities SET kev_listed = true, fixed_version = '3.0.12' WHERE cve_id = ?",
                OPENSSL);

        policyService.create(accept(match().severity(SeverityLevel.HIGH)));
        assertThat(status("shop", OPENSSL)).isEqualTo("open");
        assertThat(status("shop", ZLIB)).isEqualTo("accepted_risk");

        policyService.create(accept(match().cve(OPENSSL)));
        assertThat(status("shop", OPENSSL)).isEqualTo("accepted_risk");
    }

    @Test
    void wakeCondition_reopensAndKeepsTheInstanceOpen() {
        policyService.create(new PolicyRequest("until fixed", "no fix yet", PolicyEffect.accepted_risk, null,
                match().cve(OPENSSL).build(), new PolicyWake(false, null, true), null));
        assertThat(status("shop", OPENSSL)).isEqualTo("accepted_risk");

        jdbcTemplate.update("UPDATE vulnerabilities SET fixed_version = '3.0.12' WHERE cve_id = ?", OPENSSL);
        policyService.evaluateAll();
        assertThat(status("shop", OPENSSL)).isEqualTo("open");
        assertThat(policyId("shop", OPENSSL)).isNull();

        policyService.evaluateAll();
        assertThat(status("shop", OPENSSL)).isEqualTo("open");
    }

    @Test
    void findingThatRisesToP1_leavesAPolicyThatDoesNotNameIt() {
        policyService.create(accept(match().namespace("shop")));
        assertThat(status("shop", ZLIB)).isEqualTo("accepted_risk");

        jdbcTemplate.update("UPDATE vulnerabilities SET epss_score = 0.9, fixed_version = '1.3.1' WHERE cve_id = ?", ZLIB);
        policyService.evaluateAll();

        assertThat(status("shop", ZLIB)).isEqualTo("open");
        assertThat(status("shop", OPENSSL)).isEqualTo("accepted_risk");
    }

    @Test
    void disabledExpiredNarrowedAndDeletedPolicies_reopenWhatTheyNoLongerCover() {
        PolicyRequest all = accept(match().cve(OPENSSL));
        long id = policyService.create(all).id();
        assertThat(decided(id)).isEqualTo(2);

        policyService.update(id, accept(match().cve(OPENSSL).namespace("vendor")));
        assertThat(status("shop", OPENSSL)).isEqualTo("open");
        assertThat(status("vendor", OPENSSL)).isEqualTo("accepted_risk");

        policyService.update(id, new PolicyRequest(all.name(), all.reason(), all.effect(), false, all.match(), null, null));
        assertThat(decided(id)).isZero();

        policyService.update(id, all);
        assertThat(decided(id)).isEqualTo(2);

        jdbcTemplate.update("UPDATE policies SET expires_on = CURRENT_DATE - 1 WHERE id = ?", id);
        policyService.evaluateAll();
        assertThat(decided(id)).isZero();

        jdbcTemplate.update("UPDATE policies SET expires_on = CURRENT_DATE WHERE id = ?", id);
        policyService.evaluateAll();
        assertThat(decided(id)).isEqualTo(2);

        policyService.delete(id);
        assertThat(status("shop", OPENSSL)).isEqualTo("open");
        assertThat(status("vendor", OPENSSL)).isEqualTo("open");
        assertThat(policyRepository.count()).isZero();
    }

    @Test
    void changedEffect_isAppliedToTheInstancesAlreadyDecided() {
        long id = policyService.create(accept(match().cve(OPENSSL))).id();

        policyService.update(id, new PolicyRequest("not affected", "not used", PolicyEffect.false_positive, null,
                match().cve(OPENSSL).build(), null, null));

        assertThat(status("shop", OPENSSL)).isEqualTo("false_positive");
        assertThat(decided(id)).isEqualTo(2);
    }

    @Test
    void oldestPolicyApplies_andTheNextOneTakesOverWhenItIsDeleted() {
        long older = policyService.create(accept(match().cve(OPENSSL))).id();
        long newer = policyService.create(new PolicyRequest("not affected", "not used", PolicyEffect.false_positive,
                null, match().namespace("shop").build(), null, null)).id();

        // Both policies cover shop/openssl; reopening it makes the evaluation choose between them.
        jdbcTemplate.update("UPDATE vulnerability_instances SET status = 'open', policy_id = NULL");
        policyService.evaluateAll();

        assertThat(policyId("shop", OPENSSL)).isEqualTo(older);
        assertThat(policyId("shop", ZLIB)).isEqualTo(newer);

        policyService.delete(older);
        assertThat(policyId("shop", OPENSSL)).isEqualTo(newer);
        assertThat(status("shop", OPENSSL)).isEqualTo("false_positive");
        assertThat(status("vendor", OPENSSL)).isEqualTo("open");
    }

    @Test
    void individualDecision_winsOverThePolicy() {
        long id = policyService.create(accept(match().cve(OPENSSL))).id();

        vulnerabilitiesService.updateVulnerabilityStatus(vulnerabilityId(OPENSSL), InstanceStatus.false_positive, true);
        policyService.evaluateAll();

        assertThat(status("shop", OPENSSL)).isEqualTo("false_positive");
        assertThat(decided(id)).isZero();
    }

    @Test
    void preview_countsWhatWouldBeDecidedAndSavesNothing() {
        PolicyResponse.Preview preview = policyService.preview(accept(match().cve(OPENSSL)));

        assertThat(preview).isEqualTo(new PolicyResponse.Preview(2, 1, 2, 0, List.of("P0", "P1")));
        assertThat(policyRepository.count()).isZero();
        assertThat(status("shop", OPENSSL)).isEqualTo("open");

        jdbcTemplate.update("UPDATE vulnerabilities SET kev_listed = true, fixed_version = '3.0.12' WHERE cve_id = ?",
                OPENSSL);
        assertThat(policyService.preview(accept(match().namespace("shop"))))
                .isEqualTo(new PolicyResponse.Preview(1, 1, 1, 1, List.of("P0", "P1")));
    }

    @Test
    void policyWithoutCriteria_isRejected() {
        assertThatThrownBy(() -> policyService.create(accept(match())))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("at least one match criterion");
    }

    @Nested
    @TestPropertySource(properties = "ephor.policies.guardrail-tier=P2")
    class GuardrailAtP2 {

        @Test
        void policyWithoutCve_neverCoversP2() {
            jdbcTemplate.update("UPDATE vulnerabilities SET kev_listed = true WHERE cve_id = ?", OPENSSL);

            policyService.create(accept(match().severity(SeverityLevel.HIGH)));

            assertThat(status("shop", OPENSSL)).isEqualTo("open");
            assertThat(status("shop", ZLIB)).isEqualTo("accepted_risk");
        }
    }

    private static PolicyRequest accept(MatchBuilder match) {
        return new PolicyRequest("accepted", "not reachable", PolicyEffect.accepted_risk, null, match.build(), null, null);
    }

    private static MatchBuilder match() {
        return new MatchBuilder();
    }

    private static final class MatchBuilder {
        private List<String> cve;
        private List<SeverityLevel> severity;
        private List<String> namespace;
        private Map<String, String> labels;

        MatchBuilder cve(String... ids) {
            cve = List.of(ids);
            return this;
        }

        MatchBuilder severity(SeverityLevel... levels) {
            severity = List.of(levels);
            return this;
        }

        MatchBuilder namespace(String... namespaces) {
            namespace = List.of(namespaces);
            return this;
        }

        MatchBuilder labels(Map<String, String> wanted) {
            labels = wanted;
            return this;
        }

        PolicyMatch build() {
            return new PolicyMatch(cve, null, severity, null, null, namespace, labels, null);
        }
    }

    private String status(String namespace, String cveId) {
        return jdbcTemplate.queryForObject("SELECT status FROM vulnerability_instances WHERE id = ?", String.class,
                instanceId(namespace, cveId));
    }

    private Long policyId(String namespace, String cveId) {
        return jdbcTemplate.queryForObject("SELECT policy_id FROM vulnerability_instances WHERE id = ?", Long.class,
                instanceId(namespace, cveId));
    }

    private long decided(long policyId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM vulnerability_instances WHERE policy_id = ?",
                Long.class, policyId);
    }

    private long instanceId(String namespace, String cveId) {
        return jdbcTemplate.queryForObject("""
                SELECT vi.id FROM vulnerability_instances vi
                JOIN vulnerabilities v ON v.id = vi.vulnerability_id
                JOIN containers c ON c.id = vi.container_id
                JOIN workloads w ON w.id = c.workload_id
                WHERE w.namespace = ? AND v.cve_id = ?
                """, Long.class, namespace, cveId);
    }

    private long vulnerabilityId(String cveId) {
        return jdbcTemplate.queryForObject("SELECT id FROM vulnerabilities WHERE cve_id = ?", Long.class, cveId);
    }

    private void ingest(String namespace, Map<String, String> labels, String... cveIds) {
        ContainerData container = new ContainerData();
        container.setName("app");
        container.setImageName("registry/" + namespace);
        container.setImageTag("1.0");
        container.setVulnerabilities(List.of(cveIds).stream().map(PolicyServiceTest::vulnerability).toList());

        WorkloadData workload = new WorkloadData();
        workload.setNamespace(namespace);
        workload.setName("app");
        workload.setKind(Workload.WorkloadKind.Deployment);
        workload.setLabels(labels);
        workload.setContainers(List.of(container));

        ScanIngestRequest request = new ScanIngestRequest();
        request.setNamespace(namespace);
        request.setScanLabel("scan-1");
        request.setStatus(ScanStatus.completed);
        request.setStartedAt(Instant.now());
        request.setWorkloads(List.of(workload));
        scanIngestionService.ingestScan(request);
    }

    private static VulnerabilityData vulnerability(String cveId) {
        VulnerabilityData vulnerability = new VulnerabilityData();
        vulnerability.setCveId(cveId);
        vulnerability.setPackageName(cveId.equals(OPENSSL) ? "openssl" : "zlib");
        vulnerability.setPackageVersion("1.0");
        vulnerability.setSeverity(SeverityLevel.HIGH);
        vulnerability.setScannerType("trivy");
        vulnerability.setTitle(cveId);
        return vulnerability;
    }
}

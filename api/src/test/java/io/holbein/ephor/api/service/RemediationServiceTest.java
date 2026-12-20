package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.ContainerData;
import io.holbein.ephor.api.dto.ScanIngestRequest;
import io.holbein.ephor.api.dto.WorkloadData;
import io.holbein.ephor.api.dto.remediation.RemediationResponse;
import io.holbein.ephor.api.dto.triage.decision.CreateDecisionRequest;
import io.holbein.ephor.api.dto.triage.preparation.AddPreparationRequest;
import io.holbein.ephor.api.dto.triage.session.ChangeSessionStatusRequest;
import io.holbein.ephor.api.dto.triage.session.CreateSessionRequest;
import io.holbein.ephor.api.dto.triage.session.SessionResponse;
import io.holbein.ephor.api.dto.vulnerability.VulnerabilityData;
import io.holbein.ephor.api.entity.Workload;
import io.holbein.ephor.api.model.enums.DecisionStatus;
import io.holbein.ephor.api.model.enums.PriorityFlag;
import io.holbein.ephor.api.model.enums.RemediationStatus;
import io.holbein.ephor.api.model.enums.ScanStatus;
import io.holbein.ephor.api.model.enums.SessionStatus;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RemediationServiceTest extends BaseIntegrationTest {

    private static final String CVE = "CVE-2025-3000";

    @Autowired private RemediationService remediationService;
    @Autowired private TriageService triageService;
    @Autowired private ScanIngestionService scanIngestionService;
    @Autowired private RemediationRepository remediationRepository;
    @Autowired private TriageSessionRepository triageSessionRepository;
    @Autowired private VulnerabilityInstanceRepository vulnerabilityInstanceRepository;
    @Autowired private ContainerRepository containerRepository;
    @Autowired private WorkloadRepository workloadRepository;
    @Autowired private ScanRepository scanRepository;
    @Autowired private VulnerabilityRepository vulnerabilityRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private long vulnerabilityId;

    @BeforeEach
    void setUp() {
        cleanUp();
        ingest("shop", true);
        ingest("vendor", true);
        vulnerabilityId = jdbcTemplate.queryForObject("SELECT id FROM vulnerabilities WHERE cve_id = ?", Long.class, CVE);
        decide(DecisionStatus.needs_remediation);
    }

    @AfterEach
    void cleanUp() {
        remediationRepository.deleteAll();
        triageSessionRepository.deleteAll();
        vulnerabilityInstanceRepository.deleteAll();
        containerRepository.deleteAll();
        workloadRepository.deleteAll();
        scanRepository.deleteAll();
        vulnerabilityRepository.deleteAll();
    }

    @Test
    void remediation_isVerifiedOnceNoContainerReportsTheFinding() {
        ingest("shop", false);
        assertThat(remediation().status()).isEqualTo(RemediationStatus.open);

        ingest("vendor", false);
        assertThat(remediation().status()).isEqualTo(RemediationStatus.verified);
        assertThat(remediation().closedAt()).isNotNull();
        assertThat(instanceStatuses()).containsOnly("resolved");
    }

    @Test
    void laterDecision_closesTheRemediationAndDecidesItsInstances() {
        decide(DecisionStatus.accepted_risk);

        assertThat(remediation().status()).isEqualTo(RemediationStatus.closed);
        assertThat(instanceStatuses()).containsOnly("accepted_risk");
    }

    private RemediationResponse remediation() {
        List<RemediationResponse> remediations = remediationService.getRemediationsByVulnerability(vulnerabilityId);
        assertThat(remediations).hasSize(1);
        return remediations.getFirst();
    }

    private List<String> instanceStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT status FROM vulnerability_instances WHERE vulnerability_id = ?", String.class, vulnerabilityId);
    }

    private void decide(DecisionStatus decision) {
        SessionResponse session = triageService.createTriageSession(
                new CreateSessionRequest(LocalDate.now(), "alice", null, List.of("alice"), null));
        triageService.changeSessionStatus(session.id(),
                new ChangeSessionStatusRequest(SessionStatus.ACTIVE, "alice", null, null));
        triageService.createPreparation(new AddPreparationRequest(
                session.id(), vulnerabilityId, null, PriorityFlag.high, "alice"));
        triageService.createDecision(new CreateDecisionRequest(
                session.id(), vulnerabilityId, decision, "decided in test", "alice"));
    }

    private void ingest(String namespace, boolean vulnerable) {
        VulnerabilityData vulnerability = new VulnerabilityData();
        vulnerability.setCveId(CVE);
        vulnerability.setPackageName("curl");
        vulnerability.setPackageVersion("8.5.0");
        vulnerability.setSeverity(SeverityLevel.HIGH);
        vulnerability.setScannerType("trivy");
        vulnerability.setTitle(CVE);

        ContainerData container = new ContainerData();
        container.setName("app");
        container.setImageName("registry/" + namespace);
        container.setImageTag("1.0");
        container.setVulnerabilities(vulnerable ? List.of(vulnerability) : List.of());

        WorkloadData workload = new WorkloadData();
        workload.setNamespace(namespace);
        workload.setName("app");
        workload.setKind(Workload.WorkloadKind.Deployment);
        workload.setContainers(List.of(container));

        ScanIngestRequest request = new ScanIngestRequest();
        request.setNamespace(namespace);
        request.setScanLabel("scan-1");
        request.setStatus(ScanStatus.completed);
        request.setStartedAt(Instant.now());
        request.setWorkloads(List.of(workload));
        scanIngestionService.ingestScan(request);
    }
}

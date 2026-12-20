package io.holbein.ephor.api.export;

import com.sun.net.httpserver.HttpServer;
import io.holbein.ephor.api.dto.export.ExportResponse;
import io.holbein.ephor.api.dto.policy.PolicyMatch;
import io.holbein.ephor.api.dto.policy.PolicyRequest;
import io.holbein.ephor.api.dto.policy.PolicyResponse;
import io.holbein.ephor.api.dto.triage.decision.CreateDecisionRequest;
import io.holbein.ephor.api.dto.triage.preparation.AddPreparationRequest;
import io.holbein.ephor.api.dto.triage.session.ChangeSessionStatusRequest;
import io.holbein.ephor.api.dto.triage.session.CreateSessionRequest;
import io.holbein.ephor.api.dto.triage.session.SessionResponse;
import io.holbein.ephor.api.entity.Vulnerability;
import io.holbein.ephor.api.model.enums.DecisionStatus;
import io.holbein.ephor.api.model.enums.PolicyEffect;
import io.holbein.ephor.api.model.enums.PriorityFlag;
import io.holbein.ephor.api.model.enums.SessionStatus;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.PolicyRepository;
import io.holbein.ephor.api.repositories.RemediationRepository;
import io.holbein.ephor.api.repositories.TriageSessionRepository;
import io.holbein.ephor.api.repositories.VulnerabilityRepository;
import io.holbein.ephor.api.service.BaseIntegrationTest;
import io.holbein.ephor.api.service.PolicyService;
import io.holbein.ephor.api.service.RemediationService;
import io.holbein.ephor.api.service.TriageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class ExportTest extends BaseIntegrationTest {

    private record Request(String method, String path, String authorization, String body) {}

    private static final List<Request> REQUESTS = new CopyOnWriteArrayList<>();
    private static final HttpServer JIRA = startJira();
    private static volatile int issueStatus = 201;
    private static volatile String retryAfter;

    @Autowired private ExportWorker exportWorker;
    @Autowired private ExportService exportService;
    @Autowired private ExportRepository exportRepository;
    @Autowired private TriageService triageService;
    @Autowired private PolicyService policyService;
    @Autowired private RemediationService remediationService;
    @Autowired private RemediationRepository remediationRepository;
    @Autowired private TriageSessionRepository triageSessionRepository;
    @Autowired private VulnerabilityRepository vulnerabilityRepository;
    @Autowired private PolicyRepository policyRepository;

    private Vulnerability vulnerability;

    @DynamicPropertySource
    static void targets(DynamicPropertyRegistry registry) {
        String jira = "http://localhost:" + JIRA.getAddress().getPort();
        String itsec = "ephor.export.jira.targets.itsec.";
        registry.add(itsec + "records", () -> "triage-decisions, policies");
        registry.add(itsec + "api-url", () -> jira + "/gateway/");
        registry.add(itsec + "browse-url", () -> "https://jira.example.com/browse");
        registry.add(itsec + "auth.mode", () -> "oauth2-client-credentials");
        registry.add(itsec + "auth.token-url", () -> jira + "/token");
        registry.add(itsec + "auth.client-id", () -> "ephor");
        registry.add(itsec + "auth.client-secret", () -> "secret");
        registry.add(itsec + "project", () -> "SEC");
        registry.add(itsec + "issue-type", () -> "Vulnerability");
        registry.add(itsec + "fields.customfield_10010.value", () -> "Internal");
        registry.add(itsec + "fields.components[0].name", () -> "Platform");
        String ops = "ephor.export.jira.targets.ops.";
        registry.add(ops + "records", () -> "remediations");
        registry.add(ops + "api-url", () -> jira + "/rest/api/2");
        registry.add(ops + "auth.token", () -> "static-token");
        registry.add(ops + "project", () -> "OPS");
        registry.add(ops + "issue-type", () -> "Task");
        registry.add("ephor.export.interval", () -> "3600000");
    }

    @AfterAll
    static void stopJira() {
        JIRA.stop(0);
    }

    @BeforeEach
    void setUp() {
        exportRepository.deleteAll();
        remediationRepository.deleteAll();
        triageSessionRepository.deleteAll();
        policyRepository.deleteAll();
        vulnerabilityRepository.deleteAll();
        exportWorker.quotaPause.clear();
        REQUESTS.clear();
        issueStatus = 201;
        retryAfter = null;
        vulnerability = vulnerabilityRepository.save(Vulnerability.builder()
                .cveId("CVE-2025-4000")
                .packageName("curl")
                .packageVersion("8.5.0")
                .severity(SeverityLevel.HIGH)
                .scannerType("trivy")
                .build());
    }

    @Test
    void decision_createsOneIssueAndLaterChangesUpdateIt() {
        decide(DecisionStatus.needs_remediation);
        exportWorker.run();

        Request created = sent("POST", "/gateway/issue").getFirst();
        assertThat(created.authorization()).isEqualTo("Bearer gateway-token");
        assertThat(created.body())
                .contains("\"key\":\"SEC\"", "\"name\":\"Vulnerability\"", "CVE-2025-4000 in curl 8.5.0 (HIGH)")
                .contains("\"customfield_10010\":{\"value\":\"Internal\"}", "needs_remediation by alice")
                .contains("\"components\":[{\"name\":\"Platform\"}]");
        Request remediation = sent("POST", "/rest/api/2/issue").getFirst();
        assertThat(remediation.authorization()).isEqualTo("Bearer static-token");
        assertThat(remediation.body()).contains("\"key\":\"OPS\"", "Remediate CVE-2025-4000");

        ExportResponse export = exportService.of(RecordType.TRIAGE_DECISIONS, vulnerability.getId()).getFirst();
        assertThat(export.state()).isEqualTo(ExportState.exported);
        assertThat(export.issueUrl()).isEqualTo("https://jira.example.com/browse/SEC-1");

        REQUESTS.clear();
        remediationService.verifyGone(List.of(vulnerability.getId()));
        exportWorker.run();

        assertThat(sent("POST", "/gateway/issue")).isEmpty();
        assertThat(sent("PUT", "/gateway/issue/SEC-1").getFirst().body()).contains("verified gone by scan");
        assertThat(sent("POST", "/gateway/issue/SEC-1/comment").getFirst().body()).contains("Remediation verified");
        assertThat(sent("POST", "/rest/api/2/issue/OPS-2/comment").getFirst().body()).contains("Verified gone");
        assertThat(sent("POST", "/token")).isEmpty();
    }

    @Test
    void refusedRequest_failsUntilRetriedByHand() {
        issueStatus = 400;
        decide(DecisionStatus.accepted_risk);
        exportWorker.run();
        exportWorker.run();

        ExportResponse failed = exportService.inState(ExportState.failed).getFirst();
        assertThat(failed.lastError()).contains("400", "customfield_10020 is required");
        assertThat(sent("POST", "/gateway/issue")).hasSize(1);

        issueStatus = 201;
        assertThat(exportService.retryFailed(failed.id())).isEqualTo(1);
        exportWorker.run();
        assertThat(exportService.of(RecordType.TRIAGE_DECISIONS, vulnerability.getId()).getFirst().issueKey()).isNotNull();
    }

    @Test
    void quotaResponse_pausesTheTarget() {
        issueStatus = 429;
        retryAfter = "600";
        decide(DecisionStatus.accepted_risk);
        policyService.create(policy());
        exportWorker.run();
        exportWorker.run();

        assertThat(sent("POST", "/gateway/issue")).hasSize(1);
        assertThat(exportService.inState(ExportState.pending)).hasSize(2);
    }

    @Test
    void deletedPolicy_getsALastCommentAndNoUpdate() {
        PolicyResponse policy = policyService.create(policy());
        exportWorker.run();
        assertThat(sent("POST", "/gateway/issue").getFirst().body()).contains("Policy: accepted (accepted_risk)");
        REQUESTS.clear();

        policyService.delete(policy.id());
        exportWorker.run();

        assertThat(sent("PUT", "/gateway/issue/SEC-1")).isEmpty();
        assertThat(sent("POST", "/gateway/issue/SEC-1/comment").getFirst().body()).contains("Policy deleted by");
    }

    @Test
    void backfill_queuesWhatWasNeverExportedOnce() {
        decide(DecisionStatus.needs_remediation);
        exportRepository.deleteAll();

        assertThat(exportService.backfill()).isEqualTo(2);
        assertThat(exportService.backfill()).isZero();
    }

    private static PolicyRequest policy() {
        return new PolicyRequest("accepted", "not reachable", PolicyEffect.accepted_risk, null,
                new PolicyMatch(List.of("CVE-2025-4000"), null, null, null, null, null, null, null), null, null);
    }

    private void decide(DecisionStatus decision) {
        SessionResponse session = triageService.createTriageSession(
                new CreateSessionRequest(LocalDate.now(), "alice", null, List.of("alice"), null));
        triageService.changeSessionStatus(session.id(),
                new ChangeSessionStatusRequest(SessionStatus.ACTIVE, "alice", null, null));
        triageService.createPreparation(new AddPreparationRequest(
                session.id(), vulnerability.getId(), null, PriorityFlag.high, "alice"));
        triageService.createDecision(new CreateDecisionRequest(
                session.id(), vulnerability.getId(), decision, "decided in test", "alice"));
    }

    private static List<Request> sent(String method, String path) {
        return REQUESTS.stream()
                .filter(request -> request.method().equals(method) && request.path().equals(path))
                .toList();
    }

    private static HttpServer startJira() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                REQUESTS.add(new Request(exchange.getRequestMethod(), path,
                        exchange.getRequestHeaders().getFirst("Authorization"), body));
                boolean create = exchange.getRequestMethod().equals("POST") && path.endsWith("/issue");
                int status = 204;
                String response = "";
                if (path.equals("/token")) {
                    status = 200;
                    response = "{\"access_token\":\"gateway-token\",\"expires_in\":3600}";
                } else if (create && issueStatus != 201) {
                    status = issueStatus;
                    response = "{\"errors\":{\"customfield_10020\":\"customfield_10020 is required\"}}";
                    if (retryAfter != null) {
                        exchange.getResponseHeaders().add("Retry-After", retryAfter);
                    }
                } else if (create) {
                    status = 201;
                    String project = body.contains("\"key\":\"SEC\"") ? "SEC" : "OPS";
                    response = "{\"key\":\"" + project + "-" + REQUESTS.stream()
                            .filter(request -> request.path().endsWith("/issue")).count() + "\"}";
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    exchange.getResponseBody().write(bytes);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

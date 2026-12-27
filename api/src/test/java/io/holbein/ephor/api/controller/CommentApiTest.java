package io.holbein.ephor.api.controller;

import com.jayway.jsonpath.JsonPath;
import io.holbein.ephor.api.entity.AuditLog;
import io.holbein.ephor.api.entity.Vulnerability;
import io.holbein.ephor.api.model.enums.AuditAction;
import io.holbein.ephor.api.model.enums.EntityType;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.AuditLogRepository;
import io.holbein.ephor.api.repositories.VulnerabilityRepository;
import io.holbein.ephor.api.service.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class CommentApiTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private VulnerabilityRepository vulnerabilityRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    private long vulnerabilityId;

    @BeforeEach
    void setUp() {
        vulnerabilityId = saveVulnerability();
    }

    @Test
    void dashboardRoute_keepsItsJson() throws Exception {
        long first = addFromDashboard("alice", "First", "triage");
        long second = addFromDashboard("alice", "Second", "resolution");

        mvc.perform(get("/vulnerabilities/{id}/comments", vulnerabilityId).with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[0].comment").value("Second"))
                .andExpect(jsonPath("$[0].comment_type").value("resolution"))
                .andExpect(jsonPath("$[0].author").value("alice"))
                .andExpect(jsonPath("$[0].vulnerability_id").value(vulnerabilityId))
                .andExpect(jsonPath("$[0].created_at").isNotEmpty())
                .andExpect(jsonPath("$[1].id").value(first));
    }

    @Test
    void dashboardRoute_auditsAddAndDelete() throws Exception {
        long comment = addFromDashboard("alice", "Looking into it", "triage");
        mvc.perform(delete("/vulnerabilities/{id}/comments/{comment}", vulnerabilityId, comment).with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Comment deleted successfully"));

        assertAudited("alice", comment);
    }

    @Test
    void commentsRoute_auditsAddAndDelete() throws Exception {
        String response = mvc.perform(post("/comments/vulnerabilities/{id}", vulnerabilityId).with(analyst("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"Looking into it\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Looking into it"))
                .andExpect(jsonPath("$.comment_type").value("triage"))
                .andExpect(jsonPath("$.created_by").value("alice"))
                .andReturn().getResponse().getContentAsString();
        long comment = JsonPath.<Number>read(response, "$.id").longValue();
        mvc.perform(delete("/comments/{id}", comment).with(analyst("alice"))).andExpect(status().isNoContent());

        assertAudited("alice", comment);
    }

    @Test
    void dashboardRoute_rejectedDelete_leavesNoAuditEntry() throws Exception {
        long comment = addFromDashboard("alice", "Mine", "triage");
        long otherVulnerability = saveVulnerability();

        mvc.perform(delete("/vulnerabilities/{id}/comments/{comment}", vulnerabilityId, comment).with(analyst("bob")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/vulnerabilities/{id}/comments/{comment}", otherVulnerability, comment).with(analyst("alice")))
                .andExpect(status().isNotFound());

        assertThat(auditEntries()).extracting(AuditLog::getAction).doesNotContain(AuditAction.COMMENT_DELETED);
    }

    @Test
    void dashboardRoute_unknownVulnerability_isNotFound() throws Exception {
        mvc.perform(post("/vulnerabilities/{id}/comments", Integer.MAX_VALUE).with(analyst("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"Lost\", \"comment_type\": \"triage\"}"))
                .andExpect(status().isNotFound());
    }

    private long addFromDashboard(String username, String comment, String type) throws Exception {
        String response = mvc.perform(post("/vulnerabilities/{id}/comments", vulnerabilityId).with(analyst(username))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"%s\", \"comment_type\": \"%s\", \"author\": \"ignored\"}"
                                .formatted(comment, type)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Comment added successfully"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(response, "$.id").longValue();
    }

    private void assertAudited(String username, long comment) {
        assertThat(auditEntries()).extracting(AuditLog::getAction)
                .containsExactly(AuditAction.COMMENT_DELETED, AuditAction.COMMENT_ADDED);
        assertThat(auditEntries()).allSatisfy(entry -> {
            assertThat(entry.getPerformedBy()).isEqualTo(username);
            assertThat(JsonPath.<Number>read(entry.getDetails(), "$.commentId").longValue()).isEqualTo(comment);
        });
    }

    private List<AuditLog> auditEntries() {
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(EntityType.VULNERABILITY, vulnerabilityId);
    }

    private long saveVulnerability() {
        return vulnerabilityRepository.save(Vulnerability.builder()
                .cveId("CVE-" + UUID.randomUUID().toString().substring(0, 13))
                .packageName("openssl")
                .packageVersion("3.0.0")
                .severity(SeverityLevel.HIGH)
                .scannerType("trivy")
                .build()).getId();
    }

    private static RequestPostProcessor analyst(String username) {
        return jwt().jwt(token -> token
                .claim("preferred_username", username)
                .claim("groups", List.of("ephor-analysts")));
    }
}

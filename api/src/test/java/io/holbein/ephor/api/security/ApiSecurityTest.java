package io.holbein.ephor.api.security;

import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.controller.AuthController;
import io.holbein.ephor.api.service.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class ApiSecurityTest extends BaseIntegrationTest {

    private static final String INGEST_BODY = """
            {"namespace": "ns", "scan_label": "scan", "status": "completed", "workloads": []}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void requestWithoutToken_isRejected() throws Exception {
        mvc.perform(get("/vulnerabilities")).andExpect(status().isUnauthorized());
        mvc.perform(post("/scans/ingest").contentType(MediaType.APPLICATION_JSON).content(INGEST_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forwardedIdentityHeaders_areIgnored() throws Exception {
        mvc.perform(get("/vulnerabilities")
                        .header("X-Forwarded-User", "mallory")
                        .header("X-Forwarded-Groups", "ephor-admins"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginConfig_isPublic() throws Exception {
        mvc.perform(get("/auth/config")).andExpect(status().isOk());
    }

    @Test
    void viewer_canRead_cannotWrite() throws Exception {
        mvc.perform(get("/vulnerabilities").with(user("vera", "ephor-viewers"))).andExpect(status().isOk());
        mvc.perform(delete("/triage/sessions/1").with(user("vera", "ephor-viewers"))).andExpect(status().isForbidden());
        mvc.perform(post("/scans/ingest").with(user("vera", "ephor-viewers"))
                        .contentType(MediaType.APPLICATION_JSON).content(INGEST_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void scanner_canIngest_andNothingElse() throws Exception {
        mvc.perform(post("/scans/ingest").with(user("scanner", "ephor-scanners"))
                        .contentType(MediaType.APPLICATION_JSON).content(INGEST_BODY))
                .andExpect(status().isCreated());
        mvc.perform(get("/vulnerabilities").with(user("scanner", "ephor-scanners"))).andExpect(status().isForbidden());
    }

    @Test
    void tokenWithoutEphorRole_isForbidden() throws Exception {
        mvc.perform(get("/vulnerabilities").with(user("nobody", "some-other-group"))).andExpect(status().isForbidden());
    }

    @Test
    void tokenWithoutUsernameClaim_fallsBackToClientId() throws Exception {
        mvc.perform(get("/auth/me").with(jwt().jwt(token -> token
                        .claim("azp", "scanner-client")
                        .claim("groups", List.of("ephor-scanners")))))
                .andExpect(jsonPath("$.user.username").value("scanner-client"));
    }

    @Test
    void unknownPath_isNotFound() throws Exception {
        mvc.perform(get("/no-such-endpoint").with(user("vera", "ephor-viewers"))).andExpect(status().isNotFound());
    }

    @Test
    void everyEndpoint_declaresAPermission() {
        List<String> undeclared = handlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue().getBeanType().getPackageName().equals(AuthController.class.getPackageName()))
                .filter(entry -> entry.getValue().getBeanType() != AuthController.class)
                .filter(entry -> Optional
                        .ofNullable(AnnotatedElementUtils.findMergedAnnotation(entry.getValue().getMethod(), RequireAuth.class))
                        .or(() -> Optional.ofNullable(
                                AnnotatedElementUtils.findMergedAnnotation(entry.getValue().getBeanType(), RequireAuth.class)))
                        .map(annotation -> annotation.permissions().length == 0)
                        .orElse(true))
                .map(entry -> entry.getKey().toString())
                .toList();

        assertThat(undeclared).isEmpty();
    }

    private static RequestPostProcessor user(String username, String group) {
        return jwt().jwt(token -> token
                .claim("preferred_username", username)
                .claim("groups", List.of(group)));
    }
}

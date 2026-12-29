package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.service.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class ScanIngestApiTest extends BaseIntegrationTest {

    private static final String FINDING = """
            "vulnerabilities": [{"cve_id": "CVE-2025-3000", "package_name": "zlib", "package_version": "1.2",
                                 "severity": "HIGH", "scanner_type": "debian"}]""";

    @Autowired
    private MockMvc mvc;

    private final String namespace = "ns-" + UUID.randomUUID();

    @Test
    void failedImageScan_keepsTheFindingsOfThatContainerOpen() throws Exception {
        ingest(FINDING, FINDING)
                .andExpect(jsonPath("$.vulnerabilities").value(2));

        ingest("\"scan_failed\": true", "\"vulnerabilities\": []")
                .andExpect(jsonPath("$.auto_resolved").value(1));
    }

    private ResultActions ingest(String app, String sidecar) throws Exception {
        return send(post("/scans/ingest").content(request(app, sidecar)));
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                        .with(jwt().jwt(token -> token.claim("groups", List.of("ephor-scanners")))))
                .andExpect(status().isCreated());
    }

    private String request(String app, String sidecar) {
        return """
                {"namespace": "%1$s", "scan_label": "test", "status": "completed", "workloads": [
                  {"namespace": "%1$s", "name": "web", "kind": "Deployment", "containers": [
                    {"name": "app", %2$s}, {"name": "sidecar", %3$s}]}]}""".formatted(namespace, app, sidecar);
    }
}

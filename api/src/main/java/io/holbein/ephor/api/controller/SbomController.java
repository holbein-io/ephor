package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.model.enums.Permission;
import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.dto.sbom.SbomIngestRequest;
import io.holbein.ephor.api.dto.sbom.SbomIngestResponse;
import io.holbein.ephor.api.dto.sbom.SbomMetadata;
import io.holbein.ephor.api.entity.SbomDocument;
import io.holbein.ephor.api.service.SbomIngestionService;
import io.holbein.ephor.api.service.SbomQueryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/sbom")
@RequiredArgsConstructor
@Tag(name = "SBOM", description = "SBOM ingestion and download")
@RequireAuth(permissions = {Permission.VIEW_VULNERABILITIES})
public class SbomController {

    private static final String CYCLONEDX_MEDIA_TYPE = "application/vnd.cyclonedx+json";
    private static final String SPDX_MEDIA_TYPE = "application/spdx+json";

    private final SbomIngestionService sbomIngestionService;
    private final SbomQueryService sbomQueryService;

    @PostMapping(value = "/ingest", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequireAuth(permissions = {Permission.INGEST_SCANS})
    public ResponseEntity<SbomIngestResponse> ingest(@Valid @RequestBody SbomIngestRequest request) {
        log.info("Received SBOM ingest request for image: {}", request.getImageReference());

        SbomIngestResponse response = sbomIngestionService.ingest(request);

        HttpStatus status = "created".equals(response.getStatus()) ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/metadata")
    public ResponseEntity<SbomMetadata> getMetadata(@RequestParam("image_reference") String imageReference) {
        return sbomQueryService.getMetadata(imageReference)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/download")
    public ResponseEntity<Map<String, Object>> download(@RequestParam("image_reference") String imageReference) {
        Optional<SbomDocument> doc = sbomQueryService.find(imageReference);

        if (doc.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        SbomDocument sbom = doc.get();
        String contentType = resolveContentType(sbom.getFormat());
        String filename = String.format("sbom-%s-%s.json",
                sbom.getImageReference().replaceAll("[/:@]", "-"),
                sbom.getFormat());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(sbom.getDocument());
    }

    private String resolveContentType(String format) {
        return switch (format) {
            case "cyclonedx" -> CYCLONEDX_MEDIA_TYPE;
            case "spdx" -> SPDX_MEDIA_TYPE;
            default -> MediaType.APPLICATION_JSON_VALUE;
        };
    }
}

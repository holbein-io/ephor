package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.sbom.SbomIngestRequest;
import io.holbein.ephor.api.dto.sbom.SbomIngestResponse;
import io.holbein.ephor.api.entity.SbomDocument;
import io.holbein.ephor.api.repositories.SbomDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SbomIngestionServiceTest extends BaseIntegrationTest {

    @Autowired
    private SbomIngestionService sbomIngestionService;

    @Autowired
    private SbomDocumentRepository sbomDocumentRepository;

    @Autowired
    private SbomRetentionService sbomRetentionService;

    @BeforeEach
    void setUp() {
        sbomDocumentRepository.deleteAll();
    }

    @Test
    void ingest_newDocument_persistsWithCorrectFields() {
        SbomIngestRequest request = buildCycloneDxRequest("nginx:1.25", "sha256:abc123");

        SbomIngestResponse response = sbomIngestionService.ingest(request);

        assertThat(response.getStatus()).isEqualTo("created");
        assertThat(response.getId()).isNotNull();
        assertThat(response.getImageReference()).isEqualTo("nginx:1.25");
        assertThat(response.getContentHash()).isNotBlank();

        SbomDocument doc = sbomDocumentRepository.findById(response.getId()).orElseThrow();
        assertThat(doc.getFormat()).isEqualTo("cyclonedx");
        assertThat(doc.getImageDigest()).isEqualTo("sha256:abc123");
        assertThat(doc.getDocument()).containsKey("bomFormat");
    }

    @Test
    void ingest_duplicateContent_deduplicatesAndUpdatesMetadata() {
        SbomIngestRequest request = buildCycloneDxRequest("nginx:1.25", "sha256:abc123");
        SbomIngestResponse first = sbomIngestionService.ingest(request);

        UUID newScanGroupId = UUID.randomUUID();
        request.setScanGroupId(newScanGroupId);
        SbomIngestResponse second = sbomIngestionService.ingest(request);

        assertThat(second.getStatus()).isEqualTo("updated");
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(sbomDocumentRepository.count()).isEqualTo(1);

        SbomDocument doc = sbomDocumentRepository.findById(first.getId()).orElseThrow();
        assertThat(doc.getScanGroupId()).isEqualTo(newScanGroupId);
        assertThat(doc.getLastSeen()).isAfterOrEqualTo(doc.getFirstSeen());
    }

    @Test
    void ingest_samePackagesVolatileMetadata_deduplicates() {
        // Same package set, but Trivy's per-run serialNumber, timestamp and bom-ref all differ.
        SbomIngestRequest first = buildCycloneDxRequest("nginx:1.25", null);
        first.setSbom(Map.of(
                "bomFormat", "CycloneDX",
                "specVersion", "1.5",
                "serialNumber", "urn:uuid:11111111-1111-1111-1111-111111111111",
                "metadata", Map.of("timestamp", "2026-05-01T00:00:00Z"),
                "components", List.of(Map.of("bom-ref", "aaaa1111", "name", "openssl", "version", "3.0.12", "type", "library"))
        ));

        SbomIngestRequest second = buildCycloneDxRequest("nginx:1.25", null);
        second.setSbom(Map.of(
                "bomFormat", "CycloneDX",
                "specVersion", "1.5",
                "serialNumber", "urn:uuid:22222222-2222-2222-2222-222222222222",
                "metadata", Map.of("timestamp", "2026-05-30T12:00:00Z"),
                "components", List.of(Map.of("bom-ref", "bbbb2222", "name", "openssl", "version", "3.0.12", "type", "library"))
        ));

        sbomIngestionService.ingest(first);
        SbomIngestResponse response = sbomIngestionService.ingest(second);

        assertThat(response.getStatus()).isEqualTo("updated");
        assertThat(sbomDocumentRepository.count()).isEqualTo(1);
    }

    @Test
    void ingest_differentPackageSet_replacesTheStoredDocument() {
        SbomIngestRequest first = buildCycloneDxRequest("nginx:1.25", null);
        SbomIngestRequest second = buildCycloneDxRequest("nginx:1.25", null);
        second.setSbom(Map.of(
                "bomFormat", "CycloneDX",
                "specVersion", "1.5",
                "components", List.of(Map.of("name", "openssl", "version", "3.0.13", "type", "library"))
        ));

        sbomIngestionService.ingest(first);
        SbomIngestResponse response = sbomIngestionService.ingest(second);

        assertThat(sbomDocumentRepository.count()).isEqualTo(1);
        SbomDocument doc = sbomDocumentRepository.findById(response.getId()).orElseThrow();
        assertThat(doc.getContentHash()).isEqualTo(response.getContentHash());
        assertThat(doc.getDocument()).containsKey("components");
    }

    @Test
    void ingest_storesTheReferenceAFindingAsksFor() {
        for (String reference : List.of("docker.io/library/nginx", "registry.io:5000/app",
                "reg.io/app@sha256:abc", "reg.io/app:1.2@sha256:abc", "reg.io/app:1.2")) {
            sbomIngestionService.ingest(buildCycloneDxRequest(reference, null));
        }

        assertThat(sbomDocumentRepository.findAll()).extracting(SbomDocument::getImageReference)
                .containsExactlyInAnyOrder("docker.io/library/nginx:latest", "registry.io:5000/app:latest",
                        "reg.io/app:sha256:abc", "reg.io/app:1.2:sha256:abc", "reg.io/app:1.2");
    }

    @Test
    void retention_purgesOnlyImagesNotSeenForTheRetentionPeriod() {
        sbomIngestionService.ingest(buildCycloneDxRequest("nginx:1.25", null));
        SbomIngestResponse gone = sbomIngestionService.ingest(buildCycloneDxRequest("redis:7.2", null));
        SbomDocument stale = sbomDocumentRepository.findById(gone.getId()).orElseThrow();
        stale.setLastSeen(Instant.now().minus(91, ChronoUnit.DAYS));
        sbomDocumentRepository.save(stale);

        sbomRetentionService.purgeExpiredDocuments();

        assertThat(sbomDocumentRepository.findAll()).extracting(SbomDocument::getImageReference)
                .containsExactly("nginx:1.25");
    }

    private SbomIngestRequest buildCycloneDxRequest(String imageReference, String imageDigest) {
        SbomIngestRequest request = new SbomIngestRequest();
        request.setImageReference(imageReference);
        request.setImageDigest(imageDigest);
        request.setScanGroupId(UUID.randomUUID());
        request.setFormat("cyclonedx");
        request.setSbom(Map.of(
                "bomFormat", "CycloneDX",
                "specVersion", "1.5",
                "components", List.of(
                        Map.of("name", "openssl", "version", "3.0.12", "type", "library"),
                        Map.of("name", "zlib", "version", "1.2.13", "type", "library")
                )
        ));
        return request;
    }
}

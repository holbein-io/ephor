package io.holbein.ephor.api.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import io.holbein.ephor.api.dto.sbom.SbomIngestRequest;
import io.holbein.ephor.api.dto.sbom.SbomIngestResponse;
import io.holbein.ephor.api.entity.SbomDocument;
import io.holbein.ephor.api.exception.ValidationException;
import io.holbein.ephor.api.repositories.SbomDocumentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
public class SbomIngestionService {

    private static final long MAX_DOCUMENT_SIZE_BYTES = 5 * 1024 * 1024; // 5 MB
    private static final Set<String> SUPPORTED_FORMATS = Set.of("cyclonedx", "spdx");

    private final SbomDocumentRepository sbomDocumentRepository;
    private final ObjectMapper canonicalMapper = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .disable(SerializationFeature.INDENT_OUTPUT)
            .build();

    public SbomIngestionService(SbomDocumentRepository sbomDocumentRepository) {
        this.sbomDocumentRepository = sbomDocumentRepository;
    }

    @Transactional
    public SbomIngestResponse ingest(SbomIngestRequest request) {
        validateFormat(request.getFormat());
        validateDocumentStructure(request.getFormat(), request.getSbom());

        byte[] canonicalJson = serializeCanonical(request.getSbom());
        validateSize(canonicalJson);

        // Hash the package identities, not the raw doc: Trivy restamps serialNumber/timestamp/bom-ref each run.
        String contentHash = computeSha256(serializeCanonical(stableProjection(request.getFormat(), request.getSbom())));

        String imageReference = canonicalReference(request.getImageReference());
        Optional<SbomDocument> existing = sbomDocumentRepository.findByImageReference(imageReference);
        boolean unchanged = existing.map(doc -> doc.getContentHash().equals(contentHash)).orElse(false);

        // One SBOM per image: new content replaces the stored document.
        SbomDocument doc = existing.orElseGet(() -> SbomDocument.builder()
                .imageReference(imageReference)
                .build());
        doc.setLastSeen(Instant.now());
        if (request.getScanGroupId() != null) {
            doc.setScanGroupId(request.getScanGroupId());
        }
        if (!unchanged) {
            doc.setImageDigest(request.getImageDigest());
            doc.setContentHash(contentHash);
            doc.setFormat(request.getFormat());
            doc.setDocument(request.getSbom());
            log.info("Stored SBOM for image: {}, format: {}, hash: {}",
                    imageReference, request.getFormat(), contentHash);
        }
        doc = sbomDocumentRepository.save(doc);

        return SbomIngestResponse.builder()
                .id(doc.getId())
                .imageReference(doc.getImageReference())
                .contentHash(contentHash)
                .status(existing.isPresent() ? "updated" : "created")
                .build();
    }

    // The name:tag form a scan stores for a container, so that a finding leads to the SBOM of its image:
    // a digest takes the place of the tag and a missing tag is "latest".
    public static String canonicalReference(String imageReference) {
        int digest = imageReference.indexOf('@');
        if (digest != -1) {
            return imageReference.substring(0, digest) + ":" + imageReference.substring(digest + 1);
        }
        int colon = imageReference.lastIndexOf(':');
        boolean tagged = colon != -1 && imageReference.indexOf('/', colon) == -1;
        return tagged ? imageReference : imageReference + ":latest";
    }

    private void validateFormat(String format) {
        if (!SUPPORTED_FORMATS.contains(format)) {
            throw ValidationException.singleField("format",
                    "Unsupported SBOM format. Supported: " + SUPPORTED_FORMATS, format);
        }
    }

    private void validateDocumentStructure(String format, Map<String, Object> sbom) {
        switch (format) {
            case "cyclonedx" -> {
                if (!sbom.containsKey("bomFormat")) {
                    throw ValidationException.singleField("sbom",
                            "CycloneDX document must contain a 'bomFormat' field");
                }
            }
            case "spdx" -> {
                if (!sbom.containsKey("spdxVersion")) {
                    throw ValidationException.singleField("sbom",
                            "SPDX document must contain a 'spdxVersion' field");
                }
            }
        }
    }

    // Hash only the sorted package identities (name/version/purl). Trivy restamps serialNumber,
    // timestamp and a random per-component bom-ref every run, so hashing anything else breaks dedup.
    private Map<String, Object> stableProjection(String format, Map<String, Object> sbom) {
        List<String> identities = new ArrayList<>();
        switch (format) {
            case "cyclonedx" -> collectIdentities(sbom.get("components"), "name", "version", "purl", identities);
            case "spdx" -> collectIdentities(sbom.get("packages"), "name", "versionInfo", "downloadLocation", identities);
        }
        identities.sort(Comparator.naturalOrder());
        return Map.of("identities", identities);
    }

    private void collectIdentities(Object items, String nameKey, String versionKey, String idKey, List<String> out) {
        if (items instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> entry) {
                    out.add(entry.get(nameKey) + " " + entry.get(versionKey) + " " + entry.get(idKey));
                }
            }
        }
    }

    private byte[] serializeCanonical(Map<String, Object> sbom) {
        try {
            return canonicalMapper.writeValueAsBytes(sbom);
        } catch (JacksonException e) {
            throw ValidationException.singleField("sbom", "Failed to serialize SBOM document");
        }
    }

    private void validateSize(byte[] data) {
        if (data.length > MAX_DOCUMENT_SIZE_BYTES) {
            throw ValidationException.singleField("sbom",
                    String.format("SBOM document exceeds maximum size of %d bytes (actual: %d)",
                            MAX_DOCUMENT_SIZE_BYTES, data.length));
        }
    }

    private String computeSha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}

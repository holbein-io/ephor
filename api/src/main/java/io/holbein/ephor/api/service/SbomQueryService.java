package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.sbom.SbomMetadata;
import io.holbein.ephor.api.entity.SbomDocument;
import io.holbein.ephor.api.repositories.SbomDocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SbomQueryService {

    private final SbomDocumentRepository sbomDocumentRepository;

    public Optional<SbomDocument> find(String imageReference) {
        return sbomDocumentRepository.findByImageReference(
                SbomIngestionService.canonicalReference(imageReference));
    }

    public Optional<SbomMetadata> getMetadata(String imageReference) {
        return find(imageReference).map(this::toMetadata);
    }

    private SbomMetadata toMetadata(SbomDocument doc) {
        return SbomMetadata.builder()
                .id(doc.getId())
                .imageReference(doc.getImageReference())
                .format(doc.getFormat())
                .firstSeen(doc.getFirstSeen())
                .lastSeen(doc.getLastSeen())
                .packageCount(extractPackageCount(doc))
                .build();
    }

    private int extractPackageCount(SbomDocument doc) {
        Map<String, Object> document = doc.getDocument();
        if (document == null) {
            return 0;
        }
        Object packages = switch (doc.getFormat()) {
            case "cyclonedx" -> document.get("components");
            case "spdx" -> document.get("packages");
            default -> null;
        };
        return packages instanceof List<?> list ? list.size() : 0;
    }
}

package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.SbomDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SbomDocumentRepository extends JpaRepository<SbomDocument, UUID> {

    Optional<SbomDocument> findByImageReference(String imageReference);

    long deleteByLastSeenBefore(Instant cutoff);
}

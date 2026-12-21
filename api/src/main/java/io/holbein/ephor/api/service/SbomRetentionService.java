package io.holbein.ephor.api.service;

import io.holbein.ephor.api.repositories.SbomDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class SbomRetentionService {

    private final SbomDocumentRepository sbomDocumentRepository;

    @Value("${ephor.sbom.retention-days:90}")
    private int retentionDays;

    // Every scan refreshes last_seen of the images it finds, so an old date means the image no longer runs.
    @Scheduled(cron = "0 30 2 * * *")
    @Transactional
    public void purgeExpiredDocuments() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        long count = sbomDocumentRepository.deleteByLastSeenBefore(cutoff);
        if (count > 0) {
            log.info("Purged {} SBOMs of images not seen for {} days", count, retentionDays);
        }
    }
}

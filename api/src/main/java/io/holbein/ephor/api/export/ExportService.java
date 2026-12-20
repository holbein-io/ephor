package io.holbein.ephor.api.export;

import io.holbein.ephor.api.dto.export.ExportResponse;
import io.holbein.ephor.api.export.ExportProperties.Target;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Queues records for export (ADR-011). {@link ExportWorker} sends them. */
@Service
@RequiredArgsConstructor
public class ExportService {

    private final ExportProperties properties;
    private final ExportRepository exportRepository;

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Call inside the transaction that changed the record, so the queue entry is saved with
     * it. The comment is added to an issue that already exists; a new issue needs none.
     */
    @Transactional
    public void changed(RecordType recordType, long recordId, String comment) {
        properties.targetsFor(recordType)
                .forEach(target -> exportRepository.queue(target, recordType.name(), recordId, comment));
    }

    @Transactional(readOnly = true)
    public List<ExportResponse> of(RecordType recordType, long recordId) {
        return exportRepository.findByRecordTypeAndRecordIdOrderByTarget(recordType, recordId).stream()
                .map(this::response)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ExportResponse> inState(ExportState state) {
        return exportRepository.findByStateOrderByUpdatedAtDesc(state).stream().map(this::response).toList();
    }

    public int retryFailed(Long id) {
        return exportRepository.retryFailed(id);
    }

    /** Queues every decided vulnerability, policy and remediation that has no export yet. */
    @Transactional
    public int backfill() {
        return backfill(RecordType.TRIAGE_DECISIONS, "SELECT DISTINCT vulnerability_id FROM triage_decisions")
                + backfill(RecordType.POLICIES, "SELECT id FROM policies")
                + backfill(RecordType.REMEDIATIONS, "SELECT id FROM remediations");
    }

    private int backfill(RecordType recordType, String recordIds) {
        int queued = 0;
        for (String target : properties.targetsFor(recordType)) {
            queued += entityManager.createNativeQuery("""
                            INSERT INTO exports (target, record_type, record_id)
                            SELECT :target, :recordType, record.id FROM (%s) AS record(id)
                            ON CONFLICT (target, record_type, record_id) DO NOTHING
                            """.formatted(recordIds))
                    .setParameter("target", target)
                    .setParameter("recordType", recordType.name())
                    .executeUpdate();
        }
        return queued;
    }

    private ExportResponse response(Export export) {
        Target target = properties.getJira().getTargets().get(export.getTarget());
        return ExportResponse.from(export, target == null ? null : target.getBrowseUrl());
    }
}

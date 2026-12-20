package io.holbein.ephor.api.export;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ExportRepository extends JpaRepository<Export, Long> {

    List<Export> findByRecordTypeAndRecordIdOrderByTarget(RecordType recordType, long recordId);

    List<Export> findByStateOrderByUpdatedAtDesc(ExportState state);

    /**
     * Queues a record. A row that is already pending keeps its next attempt, so a change
     * neither cuts a backoff short nor hands a row the worker holds to a second worker.
     */
    @Modifying
    @Query(value = """
            INSERT INTO exports (target, record_type, record_id)
            VALUES (:target, :recordType, :recordId)
            ON CONFLICT (target, record_type, record_id) DO UPDATE SET
                state = 'pending',
                attempts = 0,
                version = exports.version + 1,
                updated_at = CURRENT_TIMESTAMP,
                next_attempt_at = CASE WHEN exports.state = 'pending'
                    THEN exports.next_attempt_at ELSE CURRENT_TIMESTAMP END,
                pending_comments = CASE WHEN exports.issue_key IS NULL OR CAST(:comment AS TEXT) IS NULL
                    THEN exports.pending_comments
                    ELSE array_append(exports.pending_comments, CAST(:comment AS TEXT)) END
            """, nativeQuery = true)
    void queue(@Param("target") String target, @Param("recordType") String recordType,
               @Param("recordId") long recordId, @Param("comment") String comment);

    /** Takes due rows for ten minutes; rows another worker holds are skipped. */
    @Transactional
    @Query(value = """
            UPDATE exports SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '10 minutes'
            WHERE id IN (
                SELECT id FROM exports
                WHERE state = 'pending' AND next_attempt_at <= CURRENT_TIMESTAMP
                  AND target NOT IN (:blockedTargets)
                ORDER BY id LIMIT :limit
                FOR UPDATE SKIP LOCKED)
            RETURNING id
            """, nativeQuery = true)
    List<Long> claim(@Param("blockedTargets") Collection<String> blockedTargets, @Param("limit") int limit);

    @Transactional
    @Modifying
    @Query(value = "UPDATE exports SET issue_key = :issueKey, pending_comments = '{}' WHERE id = :id", nativeQuery = true)
    void created(@Param("id") long id, @Param("issueKey") String issueKey);

    @Transactional
    @Modifying
    @Query(value = "UPDATE exports SET pending_comments = pending_comments[2:] WHERE id = :id", nativeQuery = true)
    void commentSent(@Param("id") long id);

    /** Only if nothing changed since the worker read the row; otherwise it stays pending. */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE exports SET state = :state, attempts = :attempts, last_error = :lastError,
                next_attempt_at = :nextAttemptAt, updated_at = CURRENT_TIMESTAMP
            WHERE id = :id AND version = :version
            """, nativeQuery = true)
    int finish(@Param("id") long id, @Param("version") long version, @Param("state") String state,
               @Param("attempts") int attempts, @Param("lastError") String lastError,
               @Param("nextAttemptAt") Instant nextAttemptAt);

    @Transactional
    @Modifying
    @Query(value = "UPDATE exports SET next_attempt_at = CURRENT_TIMESTAMP WHERE id = :id", nativeQuery = true)
    void release(@Param("id") long id);

    @Transactional
    @Modifying
    @Query(value = """
            UPDATE exports SET state = 'pending', attempts = 0, version = version + 1,
                next_attempt_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
            WHERE state = 'failed' AND (CAST(:id AS BIGINT) IS NULL OR id = :id)
            """, nativeQuery = true)
    int retryFailed(@Param("id") Long id);
}

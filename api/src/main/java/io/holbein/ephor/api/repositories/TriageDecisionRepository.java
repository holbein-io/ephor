package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.TriageDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface TriageDecisionRepository extends JpaRepository<TriageDecision, Long> {

    // Check if decision exists
    boolean existsByTriageSessionIdAndVulnerabilityId(Long sessionId, Long vulnerabilityId);

    List<TriageDecision> findByVulnerabilityIdOrderByCreatedAtAsc(Long vulnerabilityId);

    // Get latest triage info for a vulnerability
    interface TriageInfo {
        Long getDecisionId();
        String getTriageStatus();
        String getTriageNotes();
        java.time.Instant getDecisionDate();
        LocalDate getSessionDate();
        String[] getAttendees();
        Long getRemediationId();
        String getRemediationStatus();
        java.time.Instant getRemediationClosed();
    }

    @Query(value = """
            SELECT
                td.id as decision_id,
                td.decision as triage_status,
                td.notes as triage_notes,
                td.created_at as decision_date,
                ts.session_date,
                ts.attendees,
                r.id as remediation_id,
                r.status as remediation_status,
                r.closed_at as remediation_closed
            FROM triage_decisions td
            JOIN triage_sessions ts ON td.session_id = ts.id
            LEFT JOIN remediations r ON r.triage_decision_id = td.id
            WHERE td.vulnerability_id = :vulnerabilityId
            ORDER BY td.created_at DESC
            LIMIT 1
            """, nativeQuery = true)
    TriageInfo findLatestTriageInfoByVulnerabilityId(@Param("vulnerabilityId") Long vulnerabilityId);
}

package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.TriageSession;
import io.holbein.ephor.api.model.enums.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface TriageSessionRepository extends JpaRepository<TriageSession, Long> {

    // Spring Data derived query - equivalent to getTriageSessions() ordered by date
    List<TriageSession> findAllByOrderBySessionDateDesc();

    // Find by status
    List<TriageSession> findByStatusOrderBySessionDateDesc(SessionStatus status);

    // Find by date range
    List<TriageSession> findBySessionDateBetweenOrderBySessionDateDesc(LocalDate start, LocalDate end);

    // Find sessions with a specific prep lead
    List<TriageSession> findByPrepLeadOrderBySessionDateDesc(String prepLead);

    // Custom JPQL query - fetch session with decisions eagerly
    @Query("SELECT DISTINCT ts FROM TriageSession ts " +
            "LEFT JOIN FETCH ts.decisions d " +
            "LEFT JOIN FETCH d.vulnerability " +
            "WHERE ts.id = :id")
    Optional<TriageSession> findByIdWithDecisions(@Param("id") Long id);

    // Fetch session with all related data
    @Query("SELECT DISTINCT ts FROM TriageSession ts " +
            "LEFT JOIN FETCH ts.decisions " +
            "LEFT JOIN FETCH ts.preparations " +
            "WHERE ts.id = :id")
    Optional<TriageSession> findByIdWithAllRelations(@Param("id") Long id);

    // Update session status
    @Modifying
    @Query("UPDATE TriageSession ts SET ts.status = :status WHERE ts.id = :id")
    int updateStatus(@Param("id") Long id, @Param("status") SessionStatus status);

    // Update session status with timestamp for ACTIVE
    @Modifying
    @Query("UPDATE TriageSession ts SET ts.status = :status, ts.sessionStartedAt = :startedAt WHERE ts.id = :id")
    int updateStatusWithStartTime(@Param("id") Long id,
                                  @Param("status") SessionStatus status,
                                  @Param("startedAt") Instant startedAt);

    // Update session status with timestamp for COMPLETED
    @Modifying
    @Query("UPDATE TriageSession ts SET ts.status = :status, ts.completedAt = :completedAt WHERE ts.id = :id")
    int updateStatusWithCompletedTime(@Param("id") Long id,
                                      @Param("status") SessionStatus status,
                                      @Param("completedAt") Instant completedAt);

    // Complete session with duration metrics
    @Modifying
    @Query("UPDATE TriageSession ts SET " +
            "ts.status = 'COMPLETED', " +
            "ts.completedAt = :completedAt, " +
            "ts.sessionDurationMinutes = :sessionDuration, " +
            "ts.prepDurationMinutes = :prepDuration " +
            "WHERE ts.id = :id")
    int completeSession(@Param("id") Long id,
                        @Param("completedAt") Instant completedAt,
                        @Param("sessionDuration") Integer sessionDuration,
                        @Param("prepDuration") Integer prepDuration);

    // Count decisions for a session (using native query for complex aggregation)
    @Query(value = "SELECT COUNT(*) FROM triage_decisions WHERE session_id = :sessionId", nativeQuery = true)
    long countDecisionsBySessionId(@Param("sessionId") Long sessionId);

    Optional<TriageSession> getTriageSessionsById(Long id);

    // Check if session exists and is in specific status
    boolean existsByIdAndStatus(Long id, SessionStatus status);

    // Find active sessions (not completed)
    @Query("SELECT ts FROM TriageSession ts WHERE ts.status IN ('PREPARING', 'ACTIVE') ORDER BY ts.sessionDate DESC")
    List<TriageSession> findActiveSessions();
}

package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.TriageSession;
import io.holbein.ephor.api.model.enums.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TriageSessionRepository extends JpaRepository<TriageSession, Long> {

    // Spring Data derived query - equivalent to getTriageSessions() ordered by date
    List<TriageSession> findAllByOrderBySessionDateDesc();

    // Find by status
    List<TriageSession> findByStatusOrderBySessionDateDesc(SessionStatus status);

    Optional<TriageSession> getTriageSessionsById(Long id);
}

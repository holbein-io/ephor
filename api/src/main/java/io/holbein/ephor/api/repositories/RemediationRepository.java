package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.Remediation;
import io.holbein.ephor.api.model.enums.RemediationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RemediationRepository extends JpaRepository<Remediation, Long> {

    List<Remediation> findAllByVulnerabilityId(Long vulnerabilityId);

    @Query("SELECT DISTINCT r FROM Remediation r LEFT JOIN FETCH r.comments WHERE r.vulnerability.id = :vulnerabilityId")
    List<Remediation> findAllByVulnerabilityIdWithComments(@Param("vulnerabilityId") Long vulnerabilityId);

    @Query("SELECT r FROM Remediation r WHERE r.vulnerability.id IN :vulnerabilityIds AND r.status IN :statuses")
    List<Remediation> findActiveByVulnerabilityIds(
            @Param("vulnerabilityIds") Collection<Long> vulnerabilityIds,
            @Param("statuses") List<RemediationStatus> statuses);

}

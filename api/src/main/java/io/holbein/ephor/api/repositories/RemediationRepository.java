package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.entity.Remediation;
import io.holbein.ephor.api.entity.VulnerabilityInstance.InstanceStatus;
import io.holbein.ephor.api.model.enums.RemediationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RemediationRepository extends JpaRepository<Remediation, Long> {

    List<Remediation> findAllByVulnerabilityId(Long vulnerabilityId);

    List<Remediation> findAllByVulnerabilityIdOrderByCreatedAtDesc(Long vulnerabilityId);

    List<Remediation> findAllByVulnerabilityIdAndStatus(Long vulnerabilityId, RemediationStatus status);

    @Query("""
            SELECT r FROM Remediation r
            WHERE r.status = :status AND r.vulnerability.id IN :vulnerabilityIds
              AND NOT EXISTS (
                  SELECT 1 FROM VulnerabilityInstance vi
                  WHERE vi.vulnerability = r.vulnerability AND vi.status IN :unresolved)
            """)
    List<Remediation> findWithoutUnresolvedInstances(
            @Param("vulnerabilityIds") Collection<Long> vulnerabilityIds,
            @Param("status") RemediationStatus status,
            @Param("unresolved") List<InstanceStatus> unresolved);
}

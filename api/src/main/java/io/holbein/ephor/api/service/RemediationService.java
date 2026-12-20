package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.remediation.RemediationResponse;
import io.holbein.ephor.api.entity.Remediation;
import io.holbein.ephor.api.entity.VulnerabilityInstance.InstanceStatus;
import io.holbein.ephor.api.model.enums.RemediationStatus;
import io.holbein.ephor.api.repositories.RemediationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RemediationService {

    private static final List<InstanceStatus> UNRESOLVED = List.of(InstanceStatus.open, InstanceStatus.triaged);

    private final RemediationRepository remediationRepository;

    @Transactional(readOnly = true)
    public List<RemediationResponse> getRemediationsByVulnerability(Long vulnerabilityId) {
        return remediationRepository.findAllByVulnerabilityIdOrderByCreatedAtDesc(vulnerabilityId).stream()
                .map(RemediationResponse::from)
                .toList();
    }

    /** A later decision on the finding ends what the earlier one asked for. */
    @Transactional
    public void closeOpen(long vulnerabilityId) {
        remediationRepository.findAllByVulnerabilityIdAndStatus(vulnerabilityId, RemediationStatus.open)
                .forEach(remediation -> remediation.end(RemediationStatus.closed));
    }

    /** Verifies the open remediations of findings that a scan no longer reports in any container. */
    @Transactional
    public void verifyGone(Collection<Long> vulnerabilityIds) {
        if (vulnerabilityIds.isEmpty()) {
            return;
        }
        List<Remediation> gone = remediationRepository.findWithoutUnresolvedInstances(
                vulnerabilityIds, RemediationStatus.open, UNRESOLVED);
        gone.forEach(remediation -> remediation.end(RemediationStatus.verified));
        if (!gone.isEmpty()) {
            log.info("Verified {} remediations as gone", gone.size());
        }
    }
}

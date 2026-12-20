package io.holbein.ephor.api.service;

import io.holbein.ephor.api.dto.vulnerability.*;
import io.holbein.ephor.api.entity.Comment;
import io.holbein.ephor.api.entity.Container;
import io.holbein.ephor.api.entity.Vulnerability;
import io.holbein.ephor.api.entity.VulnerabilityInstance;
import io.holbein.ephor.api.entity.VulnerabilityInstance.InstanceStatus;
import io.holbein.ephor.api.entity.Workload;
import io.holbein.ephor.api.entity.WorkloadLabel;
import io.holbein.ephor.api.exception.ResourceNotFoundException;
import io.holbein.ephor.api.model.enums.EntityType;
import io.holbein.ephor.api.repositories.CommentRepository;
import io.holbein.ephor.api.repositories.TriageDecisionRepository;
import io.holbein.ephor.api.repositories.VulnerabilityInstanceRepository;
import io.holbein.ephor.api.repositories.VulnerabilityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class VulnerabilitiesService {

    private static final Set<InstanceStatus> RESOLVED_STATUSES = Set.of(
            InstanceStatus.resolved,
            InstanceStatus.false_positive,
            InstanceStatus.accepted_risk
    );

    private final VulnerabilityRepository vulnerabilityRepository;
    private final VulnerabilityInstanceRepository vulnerabilityInstanceRepository;
    private final CommentRepository commentRepository;
    private final CommentService commentService;
    private final TriageDecisionRepository triageDecisionRepository;
    private final RemediationService remediationService;

    public PaginatedResponse<VulnerabilityWithAffectedWorkloads> getAllVulnerabilities(VulnerabilityListQuery query) {
        return vulnerabilityRepository.findVulnerabilitiesWithFilters(query);
    }

    public Vulnerability getVulnerabilityById(long id) {
        return vulnerabilityRepository.getVulnerabilityById(id);
    }

    @Transactional(readOnly = true)
    public VulnerabilityDetailResponse getVulnerabilityDetail(long id) {
        Vulnerability v = vulnerabilityRepository.findByIdWithWorkloads(id)
                .orElseThrow(() -> ResourceNotFoundException.vulnerability(id));

        Map<Long, List<VulnerabilityInstance>> instancesByWorkload = new LinkedHashMap<>();
        for (VulnerabilityInstance vi : v.getInstances()) {
            Container c = vi.getContainer();
            if (c != null && c.getWorkload() != null) {
                instancesByWorkload.computeIfAbsent(c.getWorkload().getId(), k -> new ArrayList<>()).add(vi);
            }
        }

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        List<VulnerabilityDetailResponse.WorkloadInfo> workloads = instancesByWorkload.values().stream()
                .map(instances -> {
                    Workload w = instances.getFirst().getContainer().getWorkload();
                    List<VulnerabilityDetailResponse.ContainerStatus> containers = instances.stream()
                            .map(vi -> new VulnerabilityDetailResponse.ContainerStatus(
                                    vi.getId(),
                                    vi.getContainer().getName(),
                                    imageReference(vi.getContainer()),
                                    statusName(vi),
                                    vi.getPolicy() == null ? null : new VulnerabilityDetailResponse.PolicyRef(
                                            vi.getPolicy().getId(), vi.getPolicy().getName())))
                            .toList();
                    Set<String> workloadStatuses = new LinkedHashSet<>();
                    containers.forEach(c -> workloadStatuses.add(c.status()));
                    workloadStatuses.forEach(s -> statusCounts.merge(s, 1L, Long::sum));

                    String imageNames = containers.stream()
                            .map(VulnerabilityDetailResponse.ContainerStatus::image)
                            .distinct()
                            .collect(java.util.stream.Collectors.joining(", "));
                    Map<String, String> labels = w.getLabels().stream()
                            .collect(java.util.stream.Collectors.toMap(
                                    WorkloadLabel::getLabelKey,
                                    WorkloadLabel::getLabelValue));
                    return new VulnerabilityDetailResponse.WorkloadInfo(
                            w.getId(),
                            w.getNamespace(),
                            w.getName(),
                            w.getKind() != null ? w.getKind().name() : null,
                            imageNames,
                            StatusAggregation.overall(workloadStatuses),
                            labels,
                            containers
                    );
                })
                .toList();

        Set<String> allStatuses = new HashSet<>();
        v.getInstances().forEach(vi -> allStatuses.add(statusName(vi)));
        String status = StatusAggregation.overall(allStatuses);

        return new VulnerabilityDetailResponse(
                v.getId(),
                v.getCveId(),
                v.getPackageName(),
                v.getPackageVersion(),
                v.getSeverity(),
                v.getTitle(),
                v.getDescription(),
                v.getPrimaryUrl(),
                v.getPublishedDate(),
                v.getFixedVersion(),
                v.getScannerType(),
                v.getPackageClass(),
                v.getPackageType(),
                v.getReferences(),
                v.getCvssV3Vector(),
                v.getCvssV3Score(),
                v.isKevListed(),
                v.getKevDateAdded(),
                v.getEpssScore(),
                v.getEpssPercentile(),
                v.getFirstDetected(),
                v.getLastSeen(),
                workloads.size(),
                status,
                statusCounts,
                workloads
        );
    }

    private static String statusName(VulnerabilityInstance vi) {
        return vi.getStatus() != null ? vi.getStatus().name() : StatusAggregation.OPEN;
    }

    private static String imageReference(Container c) {
        return c.getImageName() + ":" + (c.getImageTag() != null ? c.getImageTag() : "latest");
    }

    @Transactional
    public int updateVulnerabilityStatus(long id, InstanceStatus status, boolean applyToAll) {
        // applyToAll: update ALL instances regardless of current status
        // !applyToAll with mixed status: only update open instances
        // !applyToAll with uniform status: update all instances (allows resolved -> accepted_risk etc.)
        if (RESOLVED_STATUSES.contains(status)) {
            if (applyToAll) {
                return vulnerabilityInstanceRepository.updateStatusWithResolvedAt(id, status);
            } else {
                // Try open instances first, if none, apply to all
                int updated = vulnerabilityInstanceRepository.updateStatusWithResolvedAtByCurrentStatus(
                        id, InstanceStatus.open, status);
                if (updated == 0) {
                    updated = vulnerabilityInstanceRepository.updateStatusWithResolvedAt(id, status);
                }
                return updated;
            }
        } else {
            return vulnerabilityInstanceRepository.updateStatusByVulnerabilityId(id, status);
        }
    }

    public List<Comment> getCommentsByVulnerabilityId(long vulnerabilityId) {
        return commentRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(EntityType.VULNERABILITY, vulnerabilityId);
    }

    @Transactional
    public Comment addComment(long vulnerabilityId, CommentRequest request) {
        Vulnerability vulnerability = vulnerabilityRepository.getVulnerabilityById(vulnerabilityId);
        if (vulnerability == null) {
            return null;
        }

        Comment comment = Comment.builder()
                .vulnerability(vulnerability)
                .entityType(EntityType.VULNERABILITY)
                .entityId(vulnerabilityId)
                .body(request.getComment())
                .commentType(request.getCommentType())
                .build();

        return commentRepository.save(comment);
    }

    @Transactional
    public boolean deleteComment(long commentId, long vulnerabilityId) {
        Optional<Comment> comment = commentRepository.findByIdAndEntityTypeAndEntityId(commentId, EntityType.VULNERABILITY, vulnerabilityId);
        if (comment.isEmpty()) {
            return false;
        }
        commentService.checkOwnership(comment.get());
        commentRepository.delete(comment.get());
        return true;
    }

    public TriageInfoResponse getTriageInfo(long vulnerabilityId) {
        TriageDecisionRepository.TriageInfo info =
                triageDecisionRepository.findLatestTriageInfoByVulnerabilityId(vulnerabilityId);
        if (info == null) {
            return null;
        }
        return new TriageInfoResponse(
                info.getDecisionId(),
                info.getTriageStatus(),
                info.getTriageNotes(),
                info.getDecisionDate(),
                info.getSessionDate(),
                info.getAttendees(),
                info.getRemediationId(),
                info.getRemediationStatus(),
                info.getRemediationClosed()
        );
    }

    @Transactional
    public AutoResolveResponse autoResolveVulnerabilities(int gracePeriodDays, boolean dryRun) {
        Instant cutoffDate = Instant.now().minus(gracePeriodDays, ChronoUnit.DAYS);

        List<VulnerabilityInstance> candidates = vulnerabilityInstanceRepository.findAutoResolveCandidates(cutoffDate);

        // Group by vulnerability to avoid duplicates
        Map<Long, VulnerabilityInstance> uniqueVulnerabilities = new LinkedHashMap<>();
        for (VulnerabilityInstance vi : candidates) {
            uniqueVulnerabilities.putIfAbsent(vi.getVulnerability().getId(), vi);
        }

        List<AutoResolveResponse.Candidate> candidateList = uniqueVulnerabilities.values().stream()
                .map(vi -> AutoResolveResponse.Candidate.builder()
                        .id(vi.getVulnerability().getId())
                        .cveId(vi.getVulnerability().getCveId())
                        .packageName(vi.getVulnerability().getPackageName())
                        .lastSeen(vi.getVulnerability().getLastSeen())
                        .build())
                .toList();

        if (dryRun) {
            return AutoResolveResponse.builder()
                    .resolved(0)
                    .candidates(candidateList)
                    .build();
        }

        int resolved = 0;
        for (VulnerabilityInstance vi : uniqueVulnerabilities.values()) {
            Vulnerability vuln = vi.getVulnerability();
            String reason = String.format("Auto-resolved: Not detected for %d days since %s",
                    gracePeriodDays, vuln.getLastSeen());

            int updated = vulnerabilityInstanceRepository.autoResolveByVulnerabilityId(vuln.getId(), reason);
            if (updated > 0) {
                resolved++;
                log.info("Auto-resolved vulnerability {} (ID: {})", vuln.getCveId(), vuln.getId());
            }
        }
        remediationService.verifyGone(uniqueVulnerabilities.keySet());

        return AutoResolveResponse.builder()
                .resolved(resolved)
                .candidates(candidateList)
                .build();
    }

    @Transactional
    public boolean reopenAutoResolvedVulnerability(long vulnerabilityId) {
        int updated = vulnerabilityInstanceRepository.reopenAutoResolved(vulnerabilityId);
        if (updated > 0) {
            log.info("Reopened auto-resolved vulnerability ID: {}", vulnerabilityId);
            return true;
        }
        return false;
    }
}

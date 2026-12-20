package io.holbein.ephor.api.dto.policy;

import io.holbein.ephor.api.entity.Policy;
import io.holbein.ephor.api.model.enums.PolicyEffect;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

public record PolicyResponse(
        long id,
        String name,
        String reason,
        PolicyEffect effect,
        boolean enabled,
        PolicyMatch match,
        PolicyWake wake,
        LocalDate expiresOn,
        String createdBy,
        Instant createdAt,
        Instant updatedAt,
        @Schema(description = "Finding instances this policy currently decides")
        long decidedInstances
) {
    public static PolicyResponse from(Policy policy, long decidedInstances) {
        return new PolicyResponse(
                policy.getId(),
                policy.getName(),
                policy.getReason(),
                policy.getEffect(),
                policy.isEnabled(),
                new PolicyMatch(
                        list(policy.getCveIds()),
                        list(policy.getPackageNames()),
                        policy.getSeverities() == null ? null
                                : Arrays.stream(policy.getSeverities()).map(SeverityLevel::valueOf).toList(),
                        list(policy.getTiers()),
                        policy.getFixAvailable(),
                        list(policy.getNamespaces()),
                        policy.getWorkloadLabels(),
                        list(policy.getImages())),
                new PolicyWake(policy.isWakeKevListed(), policy.getWakeEpssAtLeast(), policy.isWakeFixAvailable()),
                policy.getExpiresOn(),
                policy.getCreatedBy(),
                policy.getCreatedAt(),
                policy.getUpdatedAt(),
                decidedInstances);
    }

    private static List<String> list(String[] values) {
        return values == null ? null : List.of(values);
    }

    public record Detail(PolicyResponse policy, List<Decision> decisions) {}

    @Schema(description = "A finding instance decided by the policy")
    public record Decision(
            long instanceId,
            long vulnerabilityId,
            String cveId,
            String packageName,
            String severity,
            String namespace,
            String workload,
            String container
    ) {}

    @Schema(description = "What a policy would decide if it were saved now")
    public record Preview(
            long instances,
            long vulnerabilities,
            long workloads,
            @Schema(description = "Matching instances the policy leaves open because it names no CVE")
            long heldBack,
            @Schema(description = "The tiers a policy that names no CVE never covers")
            List<String> heldBackTiers
    ) {}
}

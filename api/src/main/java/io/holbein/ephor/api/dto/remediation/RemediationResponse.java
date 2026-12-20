package io.holbein.ephor.api.dto.remediation;

import io.holbein.ephor.api.entity.Remediation;
import io.holbein.ephor.api.entity.TriageDecision;
import io.holbein.ephor.api.model.enums.RemediationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A finding that was decided to need remediation")
public record RemediationResponse(
        long id,
        long vulnerabilityId,
        Long triageDecisionId,
        Long triageSessionId,
        @Schema(description = "open, verified (gone in a scan) or closed (by a later decision)")
        RemediationStatus status,
        String notes,
        Instant closedAt,
        Instant createdAt
) {
    public static RemediationResponse from(Remediation remediation) {
        TriageDecision decision = remediation.getTriageDecision();
        return new RemediationResponse(
                remediation.getId(),
                remediation.getVulnerability().getId(),
                decision != null ? decision.getId() : null,
                decision != null ? decision.getTriageSession().getId() : null,
                remediation.getStatus(),
                remediation.getNotes(),
                remediation.getClosedAt(),
                remediation.getCreatedAt());
    }
}

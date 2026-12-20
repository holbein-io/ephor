package io.holbein.ephor.api.dto.triage.decision;

import io.holbein.ephor.api.model.enums.DecisionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;


@Schema(description = "Request to create a triage decision on a vulnerability")
public record CreateDecisionRequest(

        @Schema(description = "ID of the triage session", example = "1")
        @NotNull
        Long sessionId,

        @Schema(description = "ID of the vulnerability being decided on", example = "42")
        @NotNull
        Long vulnerabilityId,

        @Schema(description = "Decision status", example = "needs_remediation")
        @NotNull
        DecisionStatus status,

        @Schema(description = "Decision notes")
        String notes,

        @Schema(description = "Username of the person making the decision", example = "alice")
        @NotNull
        String decidedBy
) {}

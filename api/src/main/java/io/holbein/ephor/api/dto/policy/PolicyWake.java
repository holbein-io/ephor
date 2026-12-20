package io.holbein.ephor.api.dto.policy;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

@Schema(description = "Signals that end the decision for an instance")
public record PolicyWake(
        boolean kevListed,
        @Schema(description = "EPSS probability at or above which the finding returns", example = "0.1")
        @DecimalMin("0") @DecimalMax("1")
        Double epssAtLeast,
        boolean fixAvailable
) {}

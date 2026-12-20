package io.holbein.ephor.api.dto.policy;

import io.holbein.ephor.api.model.enums.PolicyEffect;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@Schema(description = "A standing decision for every finding instance it matches")
public record PolicyRequest(
        @NotBlank @Size(max = 255)
        String name,
        @Schema(description = "Why the matching findings are accepted or not affected")
        @NotBlank
        String reason,
        @NotNull
        PolicyEffect effect,
        @Schema(description = "Defaults to true")
        Boolean enabled,
        @NotNull @Valid
        PolicyMatch match,
        @Valid
        PolicyWake wake,
        @Schema(description = "Last day the policy applies")
        LocalDate expiresOn
) {}

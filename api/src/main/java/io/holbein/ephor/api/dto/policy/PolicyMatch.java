package io.holbein.ephor.api.dto.policy;

import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.Map;

@Schema(description = "Criteria a finding instance must meet. All that are set must hold; "
        + "one with several values holds if one of them matches")
public record PolicyMatch(
        @Schema(description = "Exact CVE or advisory IDs")
        List<@NotBlank String> cveId,
        List<@NotBlank String> packageName,
        List<SeverityLevel> severity,
        @Schema(description = "Priority tiers", example = "[\"P2\", \"P3\"]")
        List<@Pattern(regexp = "P[0-3]") String> tier,
        @Schema(description = "Whether a fixed version is known")
        Boolean fixAvailable,
        List<@NotBlank String> namespace,
        @Schema(description = "Workload labels; all listed pairs must be present")
        Map<@NotBlank String, @NotBlank String> workloadLabels,
        @Schema(description = "Image repositories, without tag")
        List<@NotBlank String> image
) {}

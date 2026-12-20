package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.dto.remediation.RemediationResponse;
import io.holbein.ephor.api.model.enums.Permission;
import io.holbein.ephor.api.service.RemediationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/remediations")
@RequiredArgsConstructor
@Tag(name = "Remediations", description = "Findings decided to need remediation")
@RequireAuth(permissions = {Permission.VIEW_REMEDIATIONS})
public class RemediationController {

    private final RemediationService remediationService;

    @GetMapping("/vulnerability/{vulnerabilityId}")
    public List<RemediationResponse> getRemediationsByVulnerability(@PathVariable Long vulnerabilityId) {
        return remediationService.getRemediationsByVulnerability(vulnerabilityId);
    }
}

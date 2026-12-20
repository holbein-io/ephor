package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.dto.policy.PolicyRequest;
import io.holbein.ephor.api.dto.policy.PolicyResponse;
import io.holbein.ephor.api.model.enums.Permission;
import io.holbein.ephor.api.service.PolicyService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/policies")
@RequiredArgsConstructor
@Tag(name = "Policies", description = "Standing decisions applied to every finding instance they match")
@RequireAuth(permissions = {Permission.VIEW_TRIAGE})
public class PoliciesController {

    private final PolicyService policyService;

    @GetMapping
    public List<PolicyResponse> list() {
        return policyService.list();
    }

    @GetMapping("/{id}")
    public PolicyResponse.Detail get(@PathVariable long id) {
        return policyService.get(id);
    }

    @PostMapping("/preview")
    @RequireAuth(permissions = {Permission.MANAGE_POLICIES})
    public PolicyResponse.Preview preview(@Valid @RequestBody PolicyRequest request) {
        return policyService.preview(request);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequireAuth(permissions = {Permission.MANAGE_POLICIES})
    public PolicyResponse create(@Valid @RequestBody PolicyRequest request) {
        return policyService.create(request);
    }

    @PutMapping("/{id}")
    @RequireAuth(permissions = {Permission.MANAGE_POLICIES})
    public PolicyResponse update(@PathVariable long id, @Valid @RequestBody PolicyRequest request) {
        return policyService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequireAuth(permissions = {Permission.MANAGE_POLICIES})
    public void delete(@PathVariable long id) {
        policyService.delete(id);
    }
}

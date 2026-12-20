package io.holbein.ephor.api.controller;

import io.holbein.ephor.api.auth.RequireAuth;
import io.holbein.ephor.api.dto.export.ExportResponse;
import io.holbein.ephor.api.export.ExportService;
import io.holbein.ephor.api.export.ExportState;
import io.holbein.ephor.api.export.RecordType;
import io.holbein.ephor.api.model.enums.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/exports")
@RequiredArgsConstructor
@Tag(name = "Exports", description = "Export of decisions, policies and remediations to Jira (ADR-011)")
@RequireAuth(permissions = {Permission.VIEW_TRIAGE})
public class ExportsController {

    private final ExportService exportService;

    @GetMapping
    @Operation(summary = "The exports of one record, or without a record all exports in a state")
    public List<ExportResponse> list(
            @RequestParam(required = false, name = "record_type") RecordType recordType,
            @RequestParam(required = false, name = "record_id") Long recordId,
            @RequestParam(defaultValue = "failed") ExportState state) {
        return recordType != null && recordId != null
                ? exportService.of(recordType, recordId)
                : exportService.inState(state);
    }

    @PostMapping("/{id}/retry")
    @RequireAuth(permissions = {Permission.MANAGE_ADMIN})
    public Map<String, Integer> retry(@PathVariable long id) {
        return Map.of("queued", exportService.retryFailed(id));
    }

    @PostMapping("/retry")
    @RequireAuth(permissions = {Permission.MANAGE_ADMIN})
    @Operation(summary = "Queue every failed export again")
    public Map<String, Integer> retryAll() {
        return Map.of("queued", exportService.retryFailed(null));
    }

    @PostMapping("/backfill")
    @RequireAuth(permissions = {Permission.MANAGE_ADMIN})
    @Operation(summary = "Queue every decision, policy and remediation that was never exported")
    public Map<String, Integer> backfill() {
        return Map.of("queued", exportService.backfill());
    }
}

package io.holbein.ephor.api.dto.export;

import io.holbein.ephor.api.export.Export;
import io.holbein.ephor.api.export.ExportState;
import io.holbein.ephor.api.export.RecordType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "The export of one record to one target")
public record ExportResponse(
        long id,
        String target,
        RecordType recordType,
        @Schema(description = "ID of the vulnerability, policy or remediation")
        long recordId,
        String issueKey,
        @Schema(description = "Link to the issue, if the target has a browse URL")
        String issueUrl,
        ExportState state,
        String lastError,
        Instant updatedAt
) {
    public static ExportResponse from(Export export, String browseUrl) {
        String issueUrl = export.getIssueKey() == null || browseUrl == null
                ? null : browseUrl.replaceAll("/+$", "") + "/" + export.getIssueKey();
        return new ExportResponse(export.getId(), export.getTarget(), export.getRecordType(), export.getRecordId(),
                export.getIssueKey(), issueUrl, export.getState(), export.getLastError(), export.getUpdatedAt());
    }
}

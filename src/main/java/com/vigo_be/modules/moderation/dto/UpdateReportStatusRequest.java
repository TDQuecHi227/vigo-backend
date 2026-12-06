package com.vigo_be.modules.moderation.dto;

import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateReportStatusRequest(
        @NotNull ReportStatus status,
        @Size(max = 1000) String resolutionNote) {
}

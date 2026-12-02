package com.vigo_be.modules.moderation.dto;

import com.vigo_be.modules.moderation.model.Report.ReportTargetType;
import com.vigo_be.modules.moderation.model.Report.ReportType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateReportRequest(
        @NotNull ReportType type,
        @NotNull ReportTargetType targetType,
        @NotBlank @Size(max = 24) String targetId,
        @NotBlank @Size(max = 2000) String description) {
}

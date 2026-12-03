package com.vigo_be.modules.moderation.dto;

import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import com.vigo_be.modules.moderation.model.Report.ReportTargetType;
import com.vigo_be.modules.moderation.model.Report.ReportType;

import java.time.Instant;

public record ReportResponse(
        String id,
        String reporterId,
        String handledById,
        ReportType type,
        ReportTargetType targetType,
        String targetId,
        String description,
        ReportStatus status,
        String resolutionNote,
        Instant createdAt,
        Instant resolvedAt) {
}

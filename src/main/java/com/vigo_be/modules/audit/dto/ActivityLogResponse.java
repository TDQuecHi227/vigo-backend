package com.vigo_be.modules.audit.dto;

import java.time.Instant;

public record ActivityLogResponse(
        String id,
        String actorId,
        String tripId,
        String action,
        String entityType,
        String entityId,
        String description,
        Instant createdAt) {
}

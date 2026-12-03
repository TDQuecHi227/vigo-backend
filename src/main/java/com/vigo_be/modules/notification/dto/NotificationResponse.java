package com.vigo_be.modules.notification.dto;

import com.vigo_be.modules.notification.model.Notification.NotificationType;

import java.time.Instant;

public record NotificationResponse(
        String id,
        String tripId,
        String eventId,
        NotificationType type,
        String message,
        boolean read,
        String entityType,
        String entityId,
        Instant createdAt) {
}

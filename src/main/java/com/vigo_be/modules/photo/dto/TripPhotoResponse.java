package com.vigo_be.modules.photo.dto;

import java.time.Instant;

public record TripPhotoResponse(
        String id,
        String tripId,
        String itineraryItemId,
        String uploaderUserId,
        String downloadUrl,
        String format,
        long fileSizeBytes,
        Integer width,
        Integer height,
        String caption,
        Instant createdAt,
        Instant downloadUrlExpiresAt) {
}

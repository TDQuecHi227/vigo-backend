package com.vigo_be.modules.itinerary.dto.response;

import java.time.Instant;

public record ItemDeletionPreviewResponse(
        String itemId,
        long itemVersion,
        long voteCount,
        long commentCount,
        long collaborationVersion,
        String previewToken,
        Instant expiresAt
) {
}
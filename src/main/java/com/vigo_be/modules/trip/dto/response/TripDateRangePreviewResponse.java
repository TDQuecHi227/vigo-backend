package com.vigo_be.modules.trip.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record TripDateRangePreviewResponse(
        Instant oldStartDate,
        Instant oldEndDate,
        Instant newStartDate,
        Instant newEndDate,
        List<DayMapping> dayMappings,
        List<String> removedDayIds,
        List<String> removedItemIds,
        long voteCount,
        long commentCount,
        boolean requiresDeletionConfirmation,
        long collaborationVersion,
        String previewToken,
        Instant expiresAt
) {
    public record DayMapping(
            String oldDayId,
            int oldDayNumber,
            LocalDate oldDate,
            int newDayNumber,
            LocalDate newDate
    ) {
    }
}

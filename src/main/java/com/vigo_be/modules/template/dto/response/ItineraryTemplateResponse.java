package com.vigo_be.modules.template.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateStatus;

public record ItineraryTemplateResponse(
        String id,
        String name,
        String description,
        String destination,
        int durationDays,
        BigDecimal estimatedBudget,
        List<String> tags,
        List<TemplateDayResponse> days,
        TemplateStatus status,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt
) {
    public record TemplateDayResponse(int dayNumber, List<TemplateActivityResponse> activities) {
    }

    public record TemplateActivityResponse(
            String title,
            int order,
            String startTime,
            String endTime,
            String note,
            String placeId
    ) {
    }
}

package com.vigo_be.modules.itinerary.dto.response;

import java.util.List;

import com.vigo_be.modules.place.model.MealSlot;

public record FoodSuggestionsResponse(
        String tripId,
        String itemId,
        String itemTitle,
        String startTime,
        MealSlot mealSlot,
        String mealSlotLabel,
        String destinationKey,
        AnchorInfo anchor,
        boolean goongFallbackUsed,
        String warning,
        List<FoodSuggestionItemResponse> suggestions) {

    public record AnchorInfo(
            String source,
            String itemId,
            String name,
            Double latitude,
            Double longitude) {
    }
}

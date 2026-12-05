package com.vigo_be.modules.itinerary.dto.response;

import java.util.List;

import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place.PlaceProvider;

public record FoodSuggestionItemResponse(
        String placeId,
        String externalPlaceId,
        PlaceProvider provider,
        String name,
        String address,
        String description,
        Double latitude,
        Double longitude,
        Double rating,
        Integer priceLevel,
        String imageUrl,
        List<String> categories,
        List<MealSlot> mealSlots,
        List<String> specialties,
        boolean isCuratedLocal,
        Long distanceMeters,
        double score,
        List<String> matchReasons) {
}

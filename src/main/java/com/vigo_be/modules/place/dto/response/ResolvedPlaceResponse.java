package com.vigo_be.modules.place.dto.response;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place.PlaceProvider;

public record ResolvedPlaceResponse(
        String id,
        String externalPlaceId,
        PlaceProvider provider,
        String name,
        String address,
        Double latitude,
        Double longitude,
        List<String> categories,
        Integer priceLevel,
        Double rating,
        String imageUrl,
        Object openingHours,
        Instant updatedAt,
        String description,
        String destinationKey,
        List<MealSlot> mealSlots,
        List<String> specialties,
        Boolean isCuratedLocal) {

    public ResolvedPlaceResponse(
            String id,
            String externalPlaceId,
            PlaceProvider provider,
            String name,
            String address,
            Double latitude,
            Double longitude,
            List<String> categories,
            Integer priceLevel,
            Double rating,
            String imageUrl,
            Object openingHours,
            Instant updatedAt) {
        this(id, externalPlaceId, provider, name, address, latitude, longitude, categories,
                priceLevel, rating, imageUrl, openingHours, updatedAt, null, null, null, null, null);
    }
}

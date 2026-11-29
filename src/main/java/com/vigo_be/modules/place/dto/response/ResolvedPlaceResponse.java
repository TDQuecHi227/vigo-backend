package com.vigo_be.modules.place.dto.response;

import java.time.Instant;
import java.util.List;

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
        Instant updatedAt) {
}

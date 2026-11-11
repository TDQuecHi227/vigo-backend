package com.vigo_be.modules.place.dto.response;

import java.util.List;

import com.vigo_be.modules.place.model.Place.PlaceProvider;

public record PlaceSearchResponse(
        List<Result> results,
        int offset,
        int limit,
        Integer nextOffset
) {

    public record Result(
            PlaceProvider provider,
            String externalPlaceId,
            String name,
            String address,
            Double latitude,
            Double longitude,
            String mapUri,
            List<String> categories,
            List<Attribution> attributions
    ) {
    }

    public record Attribution(
            String provider,
            String providerUri
    ) {
    }
}

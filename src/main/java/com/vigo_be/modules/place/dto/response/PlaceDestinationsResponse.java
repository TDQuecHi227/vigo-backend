package com.vigo_be.modules.place.dto.response;

import java.util.List;

public record PlaceDestinationsResponse(
        List<Destination> results,
        List<PlaceSearchResponse.Attribution> attributions) {

    public record Destination(
            String externalPlaceId,
            String name,
            String address,
            Double latitude,
            Double longitude) {
    }
}

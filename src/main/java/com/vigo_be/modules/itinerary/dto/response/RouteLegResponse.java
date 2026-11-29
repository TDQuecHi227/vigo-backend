package com.vigo_be.modules.itinerary.dto.response;

import java.util.List;

public record RouteLegResponse(
        String fromItemId,
        String toItemId,
        String fromPlaceId,
        String toPlaceId,
        long distanceMeters,
        long durationSeconds,
        List<RouteCoordinate> polyline) {
}

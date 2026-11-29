package com.vigo_be.modules.itinerary.dto.response;

import java.util.List;

public record RouteResponse(
        String tripId,
        int dayNumber,
        String vehicle,
        long totalDistanceMeters,
        long totalDurationSeconds,
        List<RouteLegResponse> legs,
        List<RouteCoordinate> polyline) {
}

package com.vigo_be.modules.place.dto.response;

import java.time.Instant;

public record ResolvedPlaceResponse(String id, PlaceSearchResponse.Result place, Instant updatedAt) {
}

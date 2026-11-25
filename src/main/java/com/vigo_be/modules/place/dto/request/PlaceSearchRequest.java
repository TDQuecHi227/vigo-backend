package com.vigo_be.modules.place.dto.request;

import java.util.Arrays;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PlaceSearchRequest(
        @Size(max = 200) String q,
        @Size(min = 2, max = 2048) String areaId,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Min(1) @Max(50000) Integer radiusMeters,
        @Size(max = 2000)
        @Pattern(regexp = "[a-z][a-z0-9_]*(?:\\.[a-z0-9_]+)*(?:,[a-z][a-z0-9_]*(?:\\.[a-z0-9_]+)*)*")
        String categories,
        @Min(1) @Max(20) Integer limit,
        @Min(0) @Max(10000) Integer offset) {

    public PlaceSearchRequest {
        q = q == null ? "" : q.strip();
        areaId = areaId == null || areaId.isBlank() ? null : areaId.strip();
        radiusMeters = radiusMeters == null ? 5000 : radiusMeters;
        limit = limit == null ? 20 : limit;
        offset = offset == null ? 0 : offset;
        categories = categories == null
                ? "catering,accommodation,tourism,entertainment,commercial"
                : Arrays.stream(categories.split(",", -1)).map(String::strip).distinct()
                        .collect(Collectors.joining(","));
    }

    @JsonIgnore
    @AssertTrue(message = "Chọn areaId hoặc cặp latitude/longitude, không chọn cả hai.")
    public boolean isAreaValid() {
        if (areaId != null) return latitude == null && longitude == null;
        return latitude != null && longitude != null
                && Double.isFinite(latitude) && Double.isFinite(longitude);
    }
}

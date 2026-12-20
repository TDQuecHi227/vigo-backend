package com.vigo_be.modules.place.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.vigo_be.modules.place.model.PlaceCategory;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

public record PlaceSearchRequest(
        @Size(max = 200) String q,
        PlaceCategory category,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Min(1) @Max(50000) Integer radiusMeters,
        @Min(1) @Max(20) Integer limit,
        @Min(0) @Max(4) Integer priceLevel,
        @DecimalMin("0") @DecimalMax("5") Double minRating,
        @DateTimeFormat(pattern = "uuuu-MM-dd'T'HH:mm[:ss]") LocalDateTime openAt) {

    public PlaceSearchRequest {
        q = q == null ? "" : q.strip();
        radiusMeters = radiusMeters == null ? 5000 : radiusMeters;
        limit = limit == null ? 10 : limit;
    }

    public PlaceSearchRequest(String q, PlaceCategory category, Double latitude, Double longitude,
            Integer radiusMeters, Integer limit) {
        this(q, category, latitude, longitude, radiusMeters, limit, null, null, null);
    }

    @JsonIgnore
    @AssertTrue(message = "Cần nhập từ khóa tìm kiếm hoặc chọn ít nhất một bộ lọc.")
    public boolean isQueryOrCategoryPresent() {
        return !q.isBlank() || category != null || priceLevel != null || minRating != null || openAt != null;
    }

    @JsonIgnore
    @AssertTrue(message = "Cần truyền đồng thời cả latitude và longitude hoặc bỏ trống cả hai.")
    public boolean isCoordinatesValid() {
        if (latitude == null && longitude == null) {
            return true;
        }
        return latitude != null && longitude != null
                && Double.isFinite(latitude) && Double.isFinite(longitude);
    }
}

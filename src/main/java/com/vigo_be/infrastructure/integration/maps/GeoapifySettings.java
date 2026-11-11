package com.vigo_be.infrastructure.integration.maps;

import java.time.Duration;

import com.vigo_be.modules.place.exception.PlaceException;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Getter
@Component
public class GeoapifySettings {
    private final boolean enabled;
    private final String apiKey;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    public GeoapifySettings(@Value("${app.geoapify.enabled:false}") boolean enabled,
            @Value("${app.geoapify.api-key:}") String apiKey,
            @Value("${app.geoapify.connect-timeout:PT3S}") String connectTimeout,
            @Value("${app.geoapify.read-timeout:PT10S}") String readTimeout) {
        this.enabled = enabled;
        this.apiKey = apiKey.strip();
        this.connectTimeout = positiveDuration(connectTimeout);
        this.readTimeout = positiveDuration(readTimeout);
        if (enabled && this.apiKey.isEmpty()) {
            throw new IllegalArgumentException("Phải cấu hình GEOAPIFY_API_KEY khi bật Geoapify.");
        }
    }

    public void requireEnabled() {
        if (!enabled) {
            throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_NOT_CONFIGURED",
                    "Tìm kiếm địa điểm chưa được bật. Cần cấu hình Geoapify.");
        }
    }

    private Duration positiveDuration(String value) {
        Duration duration = Duration.parse(value);
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("Geoapify timeout must be positive.");
        }
        return duration;
    }
}

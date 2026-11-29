package com.vigo_be.infrastructure.integration.maps;

import java.time.Duration;

import com.vigo_be.modules.place.exception.PlaceException;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Getter
@Component
public class GoongSettings {
    private final boolean enabled;
    private final String apiKey;
    private final String baseUrl;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    public GoongSettings(
            @Value("${app.goong.enabled:false}") boolean enabled,
            @Value("${app.goong.api-key:}") String apiKey,
            @Value("${app.goong.base-url:https://rsapi.goong.io}") String baseUrl,
            @Value("${app.goong.connect-timeout:PT3S}") String connectTimeout,
            @Value("${app.goong.read-timeout:PT10S}") String readTimeout) {
        this.enabled = enabled;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        String normalizedBaseUrl = baseUrl == null ? "" : baseUrl.strip();
        while (normalizedBaseUrl.endsWith("/")) {
            normalizedBaseUrl = normalizedBaseUrl.substring(0, normalizedBaseUrl.length() - 1);
        }
        if (normalizedBaseUrl.isEmpty()) {
            throw new IllegalArgumentException("Goong baseUrl must not be blank.");
        }
        this.baseUrl = normalizedBaseUrl;
        this.connectTimeout = positiveDuration(connectTimeout);
        this.readTimeout = positiveDuration(readTimeout);
        if (enabled && this.apiKey.isEmpty()) {
            throw new IllegalArgumentException("Phải cấu hình GOONG_API_KEY khi bật Goong.");
        }
    }

    public void requireEnabled() {
        if (!enabled) {
            throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_NOT_CONFIGURED",
                    "Dịch vụ bản đồ Goong chưa được bật. Cần cấu hình GOONG_API_KEY.");
        }
    }

    private Duration positiveDuration(String value) {
        Duration duration = Duration.parse(value);
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("Goong timeout must be positive.");
        }
        return duration;
    }
}

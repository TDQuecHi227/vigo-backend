package com.vigo_be.infrastructure.integration.maps;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import com.vigo_be.modules.place.dto.request.PlaceSearchRequest;
import com.vigo_be.modules.place.exception.PlaceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Slf4j
@Component
public class GeoapifyClient {
    private final GeoapifySettings settings;
    private final GeoapifyRateLimiter limiter;
    private final RestClient http;

    public GeoapifyClient(GeoapifySettings settings, GeoapifyRateLimiter limiter,
                          @Qualifier("geoapifyRestClient") RestClient http) {
        this.settings = settings;
        this.limiter = limiter;
        this.http = http;
    }

    public GeoapifyResponse destinations(String query) {
        return request("destinations", () -> http.get().uri(builder -> builder.path("/v1/geocode/search")
                .queryParam("text", "{text}").queryParam("type", "locality")
                .queryParam("lang", "vi").queryParam("limit", 5).queryParam("format", "geojson")
                .queryParam("apiKey", "{key}").build(Map.of("text", query, "key", settings.getApiKey())))
                .accept(MediaType.APPLICATION_JSON).retrieve().body(GeoapifyResponse.class));
    }

    public GeoapifyResponse search(PlaceSearchRequest search) {
        Map<String, Object> body = new HashMap<>();
        body.put("categories", Arrays.asList(search.categories().split(",")));
        body.put("lang", "vi");
        body.put("limit", search.limit());
        body.put("offset", search.offset());
        if (!search.q().isBlank()) body.put("name", search.q());
        if (search.areaId() != null) {
            body.put("filter", Map.of("type", "place", "id", search.areaId()));
        } else {
            body.put("filter", Map.of("type", "circle", "lat", search.latitude(),
                    "lon", search.longitude(), "radius", search.radiusMeters()));
        }
        return request("search", () -> http.post().uri("/v2/places")
                .header("x-api-key", settings.getApiKey()).contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON).body(body).retrieve().body(GeoapifyResponse.class));
    }

    public GeoapifyResponse details(String externalPlaceId) {
        return request("details", () -> http.get().uri(builder -> builder.path("/v2/place-details")
                .queryParam("id", "{id}").queryParam("features", "details").queryParam("lang", "vi")
                .queryParam("apiKey", "{key}").build(Map.of("id", externalPlaceId, "key", settings.getApiKey())))
                .accept(MediaType.APPLICATION_JSON).retrieve().body(GeoapifyResponse.class));
    }

    private GeoapifyResponse request(String operation, Supplier<GeoapifyResponse> call) {
        settings.requireEnabled();
        if (!limiter.tryAcquire()) {
            throw new PlaceException(HttpStatus.TOO_MANY_REQUESTS, "PLACES_RATE_LIMITED",
                    "Có quá nhiều yêu cầu địa điểm. Vui lòng thử lại sau.");
        }
        try {
            GeoapifyResponse response = call.get();
            if (response == null || response.features() == null) {
                throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                        "Dịch vụ địa điểm trả về dữ liệu không hợp lệ.");
            }
            return response;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            // GET endpoints carry the credential in their URI. Never log the URI, body or exception.
            log.warn("Geoapify {} returned HTTP {}", operation, status);
            if (status == 400 || status == 422) {
                throw PlaceException.invalid("Khu vực, loại địa điểm hoặc ID địa điểm không hợp lệ.");
            }
            if (status == 404) {
                throw new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND", "Không tìm thấy địa điểm.");
            }
            if (status == 429) {
                throw new PlaceException(HttpStatus.TOO_MANY_REQUESTS, "PLACES_RATE_LIMITED",
                        "Dịch vụ địa điểm đã đạt giới hạn sử dụng. Vui lòng thử lại sau.");
            }
            if (status == 401 || status == 403) {
                throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_PROVIDER_UNAUTHORIZED",
                        "Geoapify chưa được cấp quyền. Cần kiểm tra cấu hình API key.");
            }
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                    "Dịch vụ địa điểm tạm thời không xử lý được yêu cầu.");
        } catch (ResourceAccessException ex) {
            log.warn("Geoapify {} connection failed", operation);
            throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_UNAVAILABLE",
                    "Không thể kết nối dịch vụ địa điểm.");
        } catch (RestClientException ex) {
            log.warn("Geoapify {} response could not be read", operation);
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                    "Không thể đọc dữ liệu từ dịch vụ địa điểm.");
        }
    }
}

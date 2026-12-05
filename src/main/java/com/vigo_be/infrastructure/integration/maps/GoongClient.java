package com.vigo_be.infrastructure.integration.maps;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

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
public class GoongClient {
    private final GoongSettings settings;
    private final GoongRateLimiter limiter;
    private final RestClient http;

    public GoongClient(GoongSettings settings, GoongRateLimiter limiter,
                       @Qualifier("goongRestClient") RestClient http) {
        this.settings = settings;
        this.limiter = limiter;
        this.http = http;
    }

    public GoongResponse.GeocodeResponse destinations(String query) {
        return request("destinations", () -> http.get()
                .uri(builder -> builder.path("/v2/geocode")
                        .queryParam("address", "{address}")
                        .queryParam("api_key", "{key}")
                        .build(Map.of("address", query, "key", settings.getApiKey())))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(GoongResponse.GeocodeResponse.class));
    }

    public GoongResponse.AutocompleteResponse autocomplete(
            String input,
            Double latitude,
            Double longitude,
            Integer radiusMeters,
            Integer limit) {
        return request("autocomplete", () -> http.get()
                .uri(builder -> {
                    var uriBuilder = builder.path("/v2/place/autocomplete")
                            .queryParam("input", "{input}")
                            .queryParam("api_key", "{key}");
                    Map<String, Object> vars = new HashMap<>();
                    vars.put("input", input);
                    vars.put("key", settings.getApiKey());
                    if (latitude != null && longitude != null) {
                        uriBuilder.queryParam("location", "{location}");
                        vars.put("location", latitude + "," + longitude);
                        if (radiusMeters != null) {
                            int radiusKm = Math.max(1, (int) Math.ceil(radiusMeters / 1000.0));
                            uriBuilder.queryParam("radius", "{radius}");
                            vars.put("radius", radiusKm);
                        }
                    }
                    if (limit != null) {
                        uriBuilder.queryParam("limit", "{limit}");
                        vars.put("limit", limit);
                    }
                    return uriBuilder.build(vars);
                })
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(GoongResponse.AutocompleteResponse.class));
    }

    public GoongResponse.PlaceDetailResponse details(String externalPlaceId) {
        return request("details", () -> http.get()
                .uri(builder -> builder.path("/v2/place/detail")
                        .queryParam("place_id", "{placeId}")
                        .queryParam("api_key", "{key}")
                        .build(Map.of("placeId", externalPlaceId, "key", settings.getApiKey())))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(GoongResponse.PlaceDetailResponse.class));
    }

    public GoongResponse.DirectionResponse direction(
            double originLat,
            double originLon,
            double destLat,
            double destLon,
            String vehicle) {
        String resolvedVehicle = (vehicle == null || vehicle.isBlank()) ? "car" : vehicle.strip();
        return request("direction", () -> http.get()
                .uri(builder -> builder.path("/v2/direction")
                        .queryParam("origin", "{origin}")
                        .queryParam("destination", "{destination}")
                        .queryParam("vehicle", "{vehicle}")
                        .queryParam("api_key", "{key}")
                        .build(Map.of(
                                "origin", originLat + "," + originLon,
                                "destination", destLat + "," + destLon,
                                "vehicle", resolvedVehicle,
                                "key", settings.getApiKey())))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(GoongResponse.DirectionResponse.class));
    }

    private <T> T request(String operation, Supplier<T> call) {
        settings.requireEnabled();
        if (!limiter.tryAcquire()) {
            throw new PlaceException(HttpStatus.TOO_MANY_REQUESTS, "PLACES_RATE_LIMITED",
                    "Có quá nhiều yêu cầu bản đồ. Vui lòng thử lại sau.");
        }
        try {
            T response = call.get();
            if (response == null) {
                throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                        "Dịch vụ bản đồ trả về dữ liệu trống.");
            }
            return response;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            // GET endpoints carry api_key in URI. Never log the URI, body, or exception.
            log.warn("Goong {} returned HTTP {}", operation, status);
            if (status == 400 || status == 422) {
                throw PlaceException.invalid("Tham số tìm kiếm, tọa độ hoặc ID địa điểm không hợp lệ.");
            }
            if (status == 404) {
                throw new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND", "Không tìm thấy địa điểm.");
            }
            if (status == 429) {
                throw new PlaceException(HttpStatus.TOO_MANY_REQUESTS, "PLACES_RATE_LIMITED",
                        "Dịch vụ bản đồ Goong đã đạt giới hạn quota. Vui lòng thử lại sau.");
            }
            if (status == 401 || status == 403) {
                throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_PROVIDER_UNAUTHORIZED",
                        "Goong API chưa được cấp quyền. Cần kiểm tra cấu hình GOONG_API_KEY.");
            }
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                    "Dịch vụ bản đồ tạm thời không xử lý được yêu cầu.");
        } catch (ResourceAccessException ex) {
            log.warn("Goong {} connection failed", operation);
            throw new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_UNAVAILABLE",
                    "Không thể kết nối dịch vụ bản đồ Goong.");
        } catch (RestClientException ex) {
            log.warn("Goong {} response could not be read", operation);
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                    "Không thể đọc dữ liệu từ dịch vụ bản đồ.");
        }
    }
}

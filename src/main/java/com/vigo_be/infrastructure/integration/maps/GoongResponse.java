package com.vigo_be.infrastructure.integration.maps;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

public final class GoongResponse {
    private GoongResponse() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AutocompleteResponse(List<Prediction> predictions, String status) {
        public AutocompleteResponse {
            predictions = predictions == null ? List.of() : List.copyOf(predictions);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Prediction(
            @JsonProperty("place_id") String placeId,
            String description,
            @JsonProperty("structured_formatting") StructuredFormatting structuredFormatting,
            List<String> types) {
        public Prediction {
            types = types == null ? List.of() : List.copyOf(types);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StructuredFormatting(
            @JsonProperty("main_text") String mainText,
            @JsonProperty("secondary_text") String secondaryText) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlaceDetailResponse(PlaceDetailResult result, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlaceDetailResult(
            @JsonProperty("place_id") String placeId,
            String name,
            @JsonProperty("formatted_address") String formattedAddress,
            Geometry geometry,
            List<String> types,
            Double rating,
            @JsonProperty("price_level") Integer priceLevel,
            @JsonProperty("formatted_phone_number") String formattedPhoneNumber,
            String website,
            @JsonProperty("opening_hours") Object openingHours) {
        public PlaceDetailResult {
            types = types == null ? List.of() : List.copyOf(types);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GeocodeResponse(List<GeocodeResult> results, String status) {
        public GeocodeResponse {
            results = results == null ? List.of() : List.copyOf(results);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GeocodeResult(
            @JsonProperty("place_id") String placeId,
            String name,
            @JsonProperty("formatted_address") String formattedAddress,
            Geometry geometry,
            List<String> types) {
        public GeocodeResult {
            types = types == null ? List.of() : List.copyOf(types);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DirectionResponse(List<Route> routes, String status) {
        public DirectionResponse {
            routes = routes == null ? List.of() : List.copyOf(routes);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Route(
            List<Leg> legs,
            @JsonProperty("overview_polyline") OverviewPolyline overviewPolyline,
            String summary) {
        public Route {
            legs = legs == null ? List.of() : List.copyOf(legs);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Leg(
            TextValue distance,
            TextValue duration,
            @JsonProperty("start_address") String startAddress,
            @JsonProperty("end_address") String endAddress,
            @JsonProperty("start_location") Location startLocation,
            @JsonProperty("end_location") Location endLocation) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TextValue(String text, Long value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OverviewPolyline(String points) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Geometry(Location location) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Location(Double lat, Double lng) {
    }
}

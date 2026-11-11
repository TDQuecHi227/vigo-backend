package com.vigo_be.infrastructure.integration.maps;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GeoapifyResponse(List<Feature> features) {
    public GeoapifyResponse {
        if (features != null) features = List.copyOf(features);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Feature(Properties properties) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Properties(@JsonProperty("place_id") String placeId, String name, String formatted,
                             @JsonProperty("address_line1") String addressLine1,
                             Double lat, Double lon, List<String> categories, Datasource datasource,
                             @JsonProperty("feature_type") String featureType) {
        public Properties {
            categories = categories == null ? List.of() : List.copyOf(categories);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Datasource(String attribution, String url) {
    }
}

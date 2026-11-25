package com.vigo_be.modules.place.service;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;

import com.vigo_be.infrastructure.integration.maps.GeoapifyClient;
import com.vigo_be.infrastructure.integration.maps.GeoapifyResponse;
import com.vigo_be.modules.place.dto.request.PlaceSearchRequest;
import com.vigo_be.modules.place.dto.response.PlaceDestinationsResponse;
import com.vigo_be.modules.place.dto.response.PlaceSearchResponse;
import com.vigo_be.modules.place.dto.response.ResolvedPlaceResponse;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.place.repository.PlaceWriteRepository;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlaceService {
    private static final List<PlaceSearchResponse.Attribution> BASE_ATTRIBUTIONS = List.of(
            new PlaceSearchResponse.Attribution("Powered by Geoapify", "https://www.geoapify.com/"),
            new PlaceSearchResponse.Attribution("© OpenStreetMap contributors",
                    "https://www.openstreetmap.org/copyright"));

    private final GeoapifyClient geoapify;
    private final PlaceRepository places;
    private final PlaceWriteRepository writes;
    private final Validator validator;

    public PlaceDestinationsResponse destinations(String query) {
        String normalized = text(query);
        if (normalized.isEmpty() || normalized.length() > 200) {
            throw PlaceException.invalid("Tên điểm đến phải có từ 1 đến 200 ký tự.");
        }
        List<GeoapifyResponse.Properties> matches = geoapify.destinations(normalized).features().stream()
                .map(this::properties).toList();
        List<PlaceDestinationsResponse.Destination> results = matches.stream()
                .map(value -> new PlaceDestinationsResponse.Destination(value.placeId(),
                        name(value), value.formatted(), value.lat(), value.lon()))
                .toList();
        var sources = new LinkedHashSet<>(BASE_ATTRIBUTIONS);
        for (var value : matches) {
            if (value.datasource() != null)
                sources.addAll(attributions(value.datasource().attribution(), value.datasource().url()));
        }
        return new PlaceDestinationsResponse(results, List.copyOf(sources));
    }

    public PlaceSearchResponse search(PlaceSearchRequest request) {
        if (request == null || !validator.validate(request).isEmpty()) {
            throw PlaceException.invalid("Chọn khu vực hoặc tọa độ và các tham số tìm kiếm hợp lệ.");
        }
        List<PlaceSearchResponse.Result> results = geoapify.search(request).features().stream()
                .map(this::properties).map(this::toSearchResult).toList();
        // A candidate offset does not guarantee that another page contains matches.
        Integer nextOffset = results.size() == request.limit() && request.offset() + request.limit() <= 10000
                ? request.offset() + request.limit()
                : null;
        return new PlaceSearchResponse(results, request.offset(), request.limit(), nextOffset);
    }

    public ResolvedPlaceResponse resolve(String externalPlaceId) {
        String id = text(externalPlaceId);
        if (id.length() < 2 || id.length() > 2048) {
            throw PlaceException.invalid("ID địa điểm không hợp lệ.");
        }
        List<GeoapifyResponse.Properties> detailProps = geoapify.details(id).features().stream()
                .map(this::properties)
                .toList();
        GeoapifyResponse.Properties selected = detailProps.stream()
                .filter(value -> "details".equals(value.featureType()) && id.equals(value.placeId()))
                .findFirst()
                .or(() -> detailProps.stream()
                        .filter(value -> "details".equals(value.featureType()))
                        .findFirst())
                .orElseThrow(() -> new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND",
                        "Không tìm thấy địa điểm đã chọn. Vui lòng tìm kiếm lại."));
        // Persist only provider-verified metadata; the client supplies just the
        // external ID.
        Place place = new Place();
        place.setProvider(PlaceProvider.GEOAPIFY);
        place.setExternalPlaceId(selected.placeId());
        place.setName(name(selected));
        place.setAddress(selected.formatted());
        place.setLatitude(selected.lat());
        place.setLongitude(selected.lon());
        place.setCategories(selected.categories());
        if (selected.datasource() != null) {
            place.setSourceAttribution(selected.datasource().attribution());
            place.setSourceUrl(safeUrl(selected.datasource().url()));
        }
        return toResolvedResponse(writes.resolve(place, Instant.now()));
    }

    public ResolvedPlaceResponse getSelectedPlace(String placeId) {
        if (placeId == null || !ObjectId.isValid(placeId))
            throw PlaceException.invalid("ID nội bộ không hợp lệ.");
        Place place = places.findByIdAndProvider(new ObjectId(placeId), PlaceProvider.GEOAPIFY)
                .orElseThrow(
                        () -> new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND", "Không tìm thấy địa điểm."));
        return toResolvedResponse(place);
    }

    private GeoapifyResponse.Properties properties(GeoapifyResponse.Feature feature) {
        GeoapifyResponse.Properties value = feature == null ? null : feature.properties();
        if (value == null || value.placeId() == null || value.placeId().isBlank()
                || value.placeId().length() < 2 || value.placeId().length() > 2048
                || value.lat() == null || !Double.isFinite(value.lat()) || Math.abs(value.lat()) > 90
                || value.lon() == null || !Double.isFinite(value.lon()) || Math.abs(value.lon()) > 180) {
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                    "Dịch vụ địa điểm trả về định danh hoặc tọa độ không hợp lệ.");
        }
        return value;
    }

    private PlaceSearchResponse.Result toSearchResult(GeoapifyResponse.Properties value) {
        String attribution = value.datasource() == null ? null : value.datasource().attribution();
        String sourceUrl = value.datasource() == null ? null : value.datasource().url();
        return new PlaceSearchResponse.Result(PlaceProvider.GEOAPIFY, value.placeId(), name(value), value.formatted(),
                value.lat(), value.lon(), mapUri(value.lat(), value.lon()), value.categories(),
                attributions(attribution, sourceUrl));
    }

    private ResolvedPlaceResponse toResolvedResponse(Place place) {
        PlaceSearchResponse.Result result = new PlaceSearchResponse.Result(PlaceProvider.GEOAPIFY,
                place.getExternalPlaceId(), place.getName(), place.getAddress(), place.getLatitude(),
                place.getLongitude(),
                mapUri(place.getLatitude(), place.getLongitude()),
                place.getCategories() == null ? List.of() : List.copyOf(place.getCategories()),
                attributions(place.getSourceAttribution(), place.getSourceUrl()));
        return new ResolvedPlaceResponse(place.getId().toHexString(), result, place.getUpdatedAt());
    }

    private List<PlaceSearchResponse.Attribution> attributions(String text, String sourceUrl) {
        List<PlaceSearchResponse.Attribution> result = new ArrayList<>(BASE_ATTRIBUTIONS);
        String url = safeUrl(sourceUrl);
        if (text != null && !text.isBlank() && result.stream().noneMatch(value -> value.provider().equals(text)
                || (url != null && url.equals(value.providerUri())))) {
            result.add(new PlaceSearchResponse.Attribution(text, url));
        }
        return List.copyOf(result);
    }

    private String name(GeoapifyResponse.Properties value) {
        if (value.name() != null && !value.name().isBlank())
            return value.name();
        return value.addressLine1() == null ? value.formatted() : value.addressLine1();
    }

    private String mapUri(Double latitude, Double longitude) {
        if (latitude == null || longitude == null)
            return null;
        return "https://www.openstreetmap.org/?mlat=" + latitude + "&mlon=" + longitude
                + "#map=16/" + latitude + "/" + longitude;
    }

    private String safeUrl(String value) {
        if (value == null)
            return null;
        try {
            URI uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null ? uri.toASCIIString() : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String text(String value) {
        return value == null ? "" : value.strip();
    }
}

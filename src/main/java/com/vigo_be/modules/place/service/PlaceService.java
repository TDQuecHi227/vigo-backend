package com.vigo_be.modules.place.service;

import java.time.Instant;
import java.util.List;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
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
    private static final String GOONG_ATTRIBUTION_TEXT = "Powered by Goong Maps";
    private static final String GOONG_ATTRIBUTION_URL = "https://goong.io/";
    private static final List<PlaceSearchResponse.Attribution> BASE_ATTRIBUTIONS = List.of(
            new PlaceSearchResponse.Attribution(GOONG_ATTRIBUTION_TEXT, GOONG_ATTRIBUTION_URL));

    private final GoongClient goong;
    private final PlaceRepository places;
    private final PlaceWriteRepository writes;
    private final Validator validator;

    public PlaceDestinationsResponse destinations(String query) {
        String normalized = text(query);
        if (normalized.isEmpty() || normalized.length() > 200) {
            throw PlaceException.invalid("Tên điểm đến phải có từ 1 đến 200 ký tự.");
        }
        GoongResponse.GeocodeResponse response = goong.destinations(normalized);
        List<PlaceDestinationsResponse.Destination> results = response.results().stream()
                .filter(this::hasValidDestination)
                .map(this::toDestination)
                .toList();
        return new PlaceDestinationsResponse(results, BASE_ATTRIBUTIONS);
    }

    public PlaceSearchResponse search(PlaceSearchRequest request) {
        if (request == null || !validator.validate(request).isEmpty()) {
            throw PlaceException.invalid("Tham số tìm kiếm địa điểm không hợp lệ.");
        }
        String input = request.q().isBlank()
                ? request.category().defaultKeyword()
                : request.q();
        GoongResponse.AutocompleteResponse response = goong.autocomplete(
                input,
                request.latitude(),
                request.longitude(),
                request.radiusMeters(),
                request.limit());
        List<PlaceSearchResponse.Result> results = response.predictions().stream()
                .filter(prediction -> prediction != null && !text(prediction.placeId()).isEmpty())
                .map(this::toSearchResult)
                .toList();
        return new PlaceSearchResponse(results, 0, request.limit(), null);
    }

    public ResolvedPlaceResponse resolve(String externalPlaceId) {
        String id = text(externalPlaceId);
        if (id.length() < 2 || id.length() > 2048) {
            throw PlaceException.invalid("ID địa điểm không hợp lệ.");
        }
        GoongResponse.PlaceDetailResponse response = goong.details(id);
        GoongResponse.PlaceDetailResult detail = response.result();
        if (detail == null) {
            throw new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND",
                    "Không tìm thấy địa điểm đã chọn. Vui lòng tìm kiếm lại.");
        }
        String resolvedId = text(detail.placeId());
        GoongResponse.Location location = detail.geometry() == null ? null : detail.geometry().location();
        if (resolvedId.length() < 2 || resolvedId.length() > 2048 || !isValidCoordinates(location)) {
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_INVALID_RESPONSE",
                    "Dịch vụ địa điểm trả về định danh hoặc tọa độ không hợp lệ.");
        }

        Place place = new Place();
        place.setProvider(PlaceProvider.GOONG);
        place.setExternalPlaceId(resolvedId);
        place.setName(firstNonBlank(detail.name(), detail.formattedAddress()));
        place.setAddress(text(detail.formattedAddress()).isEmpty() ? null : detail.formattedAddress().strip());
        place.setLatitude(location.lat());
        place.setLongitude(location.lng());
        place.setCategories(detail.types());
        place.setRating(detail.rating());
        place.setPriceLevel(detail.priceLevel());
        place.setPhone(detail.formattedPhoneNumber());
        place.setWebsite(detail.website());
        place.setOpeningHours(detail.openingHours());
        place.setSourceAttribution(GOONG_ATTRIBUTION_TEXT);
        place.setSourceUrl(GOONG_ATTRIBUTION_URL);
        return toResolvedResponse(writes.resolve(place, Instant.now()));
    }

    public ResolvedPlaceResponse getSelectedPlace(String placeId) {
        if (placeId == null || !ObjectId.isValid(placeId)) {
            throw PlaceException.invalid("ID nội bộ không hợp lệ.");
        }
        Place place = places.findById(new ObjectId(placeId))
                .orElseThrow(() -> new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND",
                        "Không tìm thấy địa điểm."));
        return toResolvedResponse(place);
    }

    private boolean hasValidDestination(GoongResponse.GeocodeResult result) {
        return result != null
                && result.geometry() != null
                && isValidCoordinates(result.geometry().location())
                && (!text(result.formattedAddress()).isEmpty() || !text(result.name()).isEmpty());
    }

    private PlaceDestinationsResponse.Destination toDestination(GoongResponse.GeocodeResult result) {
        GoongResponse.Location location = result.geometry().location();
        String name = firstNonBlank(result.name(), result.formattedAddress());
        String address = text(result.formattedAddress()).isEmpty() ? name : result.formattedAddress().strip();
        String externalId = text(result.placeId()).isEmpty() ? null : result.placeId().strip();
        return new PlaceDestinationsResponse.Destination(externalId, name, address, location.lat(), location.lng());
    }

    private PlaceSearchResponse.Result toSearchResult(GoongResponse.Prediction prediction) {
        String mainText = prediction.structuredFormatting() == null
                ? null
                : prediction.structuredFormatting().mainText();
        String name = firstNonBlank(mainText, prediction.description());
        String address = text(prediction.description()).isEmpty() ? name : prediction.description().strip();
        return new PlaceSearchResponse.Result(
                PlaceProvider.GOONG,
                prediction.placeId().strip(),
                name,
                address,
                null,
                null,
                null,
                prediction.types(),
                BASE_ATTRIBUTIONS);
    }

    private ResolvedPlaceResponse toResolvedResponse(Place place) {
        List<String> categories = place.getCategories() == null ? List.of() : List.copyOf(place.getCategories());
        List<com.vigo_be.modules.place.model.MealSlot> mealSlots = place.getMealSlots() == null
                ? List.of()
                : List.copyOf(place.getMealSlots());
        List<String> specialties = place.getSpecialties() == null
                ? List.of()
                : List.copyOf(place.getSpecialties());
        return new ResolvedPlaceResponse(
                place.getId() == null ? null : place.getId().toHexString(),
                place.getExternalPlaceId(),
                place.getProvider(),
                place.getName(),
                place.getAddress(),
                place.getLatitude(),
                place.getLongitude(),
                categories,
                place.getPriceLevel(),
                place.getRating(),
                place.getImageUrl(),
                place.getOpeningHours(),
                place.getUpdatedAt(),
                place.getDescription(),
                place.getDestinationKey(),
                mealSlots,
                specialties,
                place.getIsCuratedLocal());
    }

    private boolean isValidCoordinates(GoongResponse.Location location) {
        return location != null
                && location.lat() != null && Double.isFinite(location.lat()) && Math.abs(location.lat()) <= 90
                && location.lng() != null && Double.isFinite(location.lng()) && Math.abs(location.lng()) <= 180;
    }

    private String firstNonBlank(String primary, String fallback) {
        String first = text(primary);
        if (!first.isEmpty()) {
            return first;
        }
        String second = text(fallback);
        return second.isEmpty() ? null : second;
    }

    private String text(String value) {
        return value == null ? "" : value.strip();
    }
}

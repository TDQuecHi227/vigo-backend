package com.vigo_be.modules.place.service;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
import com.vigo_be.modules.place.dto.request.PlaceSearchRequest;
import com.vigo_be.modules.place.dto.response.PlaceDestinationsResponse;
import com.vigo_be.modules.place.dto.response.PlaceSearchResponse;
import com.vigo_be.modules.place.dto.response.ResolvedPlaceResponse;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import com.vigo_be.modules.place.model.PlaceCategory;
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
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Duration SEARCH_CACHE_TTL = Duration.ofMinutes(5);
    private static final int SEARCH_CACHE_MAX_ENTRIES = 512;
    private static final int FILTER_CANDIDATE_LIMIT = 20;
    private static final int DETAIL_REQUEST_LIMIT = 3;
    private static final String CURATED_ID_PREFIX = "vigo-curated-";

    private final GoongClient goong;
    private final PlaceRepository places;
    private final PlaceWriteRepository writes;
    private final Validator validator;
    private final Cache<SearchKey, List<GoongResponse.Prediction>> searchCache = Caffeine.newBuilder()
            .maximumSize(SEARCH_CACHE_MAX_ENTRIES)
            .expireAfterWrite(SEARCH_CACHE_TTL)
            .build();
    private final Cache<String, GoongResponse.PlaceDetailResult> detailCache = Caffeine.newBuilder()
            .maximumSize(SEARCH_CACHE_MAX_ENTRIES)
            .expireAfterWrite(SEARCH_CACHE_TTL)
            .build();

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
        String input = WHITESPACE.matcher(request.q()).replaceAll(" ").strip();
        boolean filtered = request.category() != null || request.priceLevel() != null
                || request.minRating() != null || request.openAt() != null;
        if (input.isEmpty()) {
            if (!filtered) {
                throw PlaceException.invalid("Cần nhập từ khóa tìm kiếm hoặc chọn danh mục địa điểm.");
            }
            input = (request.category() == null ? PlaceCategory.OTHER : request.category()).defaultKeyword();
        }
        SearchKey key = new SearchKey(input.toLowerCase(Locale.ROOT), request.latitude(), request.longitude(),
                request.radiusMeters(), filtered ? FILTER_CANDIDATE_LIMIT : request.limit());
        if (filtered) {
            return searchWithFilters(key, request);
        }
        List<PlaceSearchResponse.Result> results = searchCache.get(key, this::searchGoong).stream()
                .limit(request.limit())
                .map(this::toSearchResult)
                .toList();
        return new PlaceSearchResponse(results, 0, request.limit(), null);
    }

    private List<GoongResponse.Prediction> searchGoong(SearchKey key) {
        GoongResponse.AutocompleteResponse response = goong.autocomplete(
                key.query(),
                key.latitude(),
                key.longitude(),
                key.radiusMeters(),
                key.limit());
        // Goong có thể trả HTTP 200 kèm lỗi nghiệp vụ trong JSON.
        // Lỗi đi ra khỏi hàm nạp và không trở thành một mục cache.
        if (!"OK".equalsIgnoreCase(response.status())
                && !("ZERO_RESULTS".equalsIgnoreCase(response.status()) && response.predictions().isEmpty())) {
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                    "Dịch vụ bản đồ tạm thời không xử lý được yêu cầu tìm kiếm.");
        }
        return response.predictions().stream()
                .filter(prediction -> prediction != null && !text(prediction.placeId()).isEmpty())
                .limit(key.limit())
                .toList();
    }

    private PlaceSearchResponse searchWithFilters(SearchKey key, PlaceSearchRequest request) {
        List<PlaceSearchResponse.Result> curated = searchCuratedPlaces(request);
        List<GoongResponse.Prediction> predictions;
        try {
            predictions = searchCache.get(key, this::searchGoong);
        } catch (PlaceException exception) {
            if (curated.isEmpty()) {
                throw exception;
            }
            return new PlaceSearchResponse(curated, 0, request.limit(), null, true);
        }

        Map<String, Place> storedPlaces = lookupSavedPlaces(predictions);
        List<PlaceSearchResponse.Result> results = new ArrayList<>();
        boolean partial = false;
        int detailRequests = 0;
        Set<String> seen = new HashSet<>();
        for (GoongResponse.Prediction prediction : predictions) {
            String id = prediction.placeId().strip();
            if (!seen.add(id)) {
                continue;
            }
            var cachedDetail = detailCache.getIfPresent(id);
            Place candidate = combinePlace(prediction, storedPlaces.get(id), cachedDetail);
            if (!PlaceSearchFilters.matchesKnownFields(candidate, request)) {
                continue;
            }
            if (!PlaceSearchFilters.hasRequiredFields(candidate, request) && cachedDetail == null) {
                if (detailRequests >= DETAIL_REQUEST_LIMIT) {
                    partial = true;
                    continue;
                }
                detailRequests++;
                try {
                    candidate = combinePlace(prediction, storedPlaces.get(id), detailCache.get(id, this::loadGoongDetail));
                } catch (PlaceException exception) {
                    partial |= exception.getStatus() != HttpStatus.NOT_FOUND;
                    continue;
                }
            }
            if (PlaceSearchFilters.hasRequiredFields(candidate, request)
                    && PlaceSearchFilters.matchesKnownFields(candidate, request)) {
                results.add(toSearchResult(candidate));
            }
            if (results.size() == request.limit()) {
                break;
            }
        }
        results.addAll(curated.stream().limit(request.limit() - results.size()).toList());
        return new PlaceSearchResponse(List.copyOf(results), 0, request.limit(), null, partial);
    }

    private Map<String, Place> lookupSavedPlaces(List<GoongResponse.Prediction> predictions) {
        if (predictions.isEmpty()) {
            return Map.of();
        }
        List<String> externalIds = predictions.stream().map(prediction -> prediction.placeId().strip())
                .distinct().toList();
        return places.findByProviderAndExternalPlaceIdIn(PlaceProvider.GOONG, externalIds).stream()
                .collect(Collectors.toMap(Place::getExternalPlaceId, place -> place, (first, second) -> first));
    }

    private Place combinePlace(GoongResponse.Prediction prediction, Place stored, GoongResponse.PlaceDetailResult detail) {
        PlaceSearchResponse.Result suggestion = toSearchResult(prediction);
        Place candidate = new Place();
        candidate.setProvider(PlaceProvider.GOONG);
        candidate.setExternalPlaceId(suggestion.externalPlaceId());
        candidate.setName(suggestion.name());
        candidate.setAddress(suggestion.address());
        candidate.setCategories(suggestion.categories());
        if (stored != null) {
            candidate.setLatitude(stored.getLatitude());
            candidate.setLongitude(stored.getLongitude());
            candidate.setPriceLevel(stored.getPriceLevel());
            candidate.setRating(stored.getRating());
            candidate.setOpeningHours(stored.getOpeningHours());
            if (stored.getCategories() != null && !stored.getCategories().isEmpty()) {
                candidate.setCategories(stored.getCategories());
            }
        }
        if (detail != null) {
            GoongResponse.Location coordinates = detail.geometry() == null ? null : detail.geometry().location();
            if (isValidCoordinates(coordinates)) {
                candidate.setLatitude(coordinates.lat());
                candidate.setLongitude(coordinates.lng());
            }
            if (!detail.types().isEmpty()) {
                candidate.setCategories(detail.types());
            }
            if (detail.priceLevel() != null) {
                candidate.setPriceLevel(detail.priceLevel());
            }
            if (detail.rating() != null) {
                candidate.setRating(detail.rating());
            }
            if (detail.openingHours() != null) {
                candidate.setOpeningHours(detail.openingHours());
            }
        }
        return candidate;
    }

    private List<PlaceSearchResponse.Result> searchCuratedPlaces(PlaceSearchRequest request) {
        String query = searchableText(request.q());
        List<String> words = query.isEmpty() ? List.of() : Arrays.asList(query.split(" "));
        return places.findByProviderAndIsCuratedLocalTrue(PlaceProvider.VIGO_CURATED).stream()
                .filter(place -> text(place.getExternalPlaceId()).startsWith(CURATED_ID_PREFIX))
                .filter(place -> PlaceSearchFilters.hasRequiredFields(place, request))
                .filter(place -> PlaceSearchFilters.matchesKnownFields(place, request))
                .filter(place -> withinSearchRadius(place, request))
                .filter(place -> {
                    String haystack = searchableText(text(place.getName()) + " " + text(place.getAddress()));
                    return words.stream().allMatch(haystack::contains);
                })
                .limit(request.limit())
                .map(this::toSearchResult)
                .toList();
    }

    private boolean withinSearchRadius(Place place, PlaceSearchRequest request) {
        if (request.latitude() == null) {
            return true;
        }
        if (!isValidCoordinates(new GoongResponse.Location(place.getLatitude(), place.getLongitude()))) {
            return false;
        }
        double lat1 = Math.toRadians(request.latitude());
        double lat2 = Math.toRadians(place.getLatitude());
        double longitudeDifference = Math.toRadians(place.getLongitude() - request.longitude());
        double sineLat = Math.sin((lat2 - lat1) / 2);
        double sineLon = Math.sin(longitudeDifference / 2);
        double a = sineLat * sineLat + Math.cos(lat1) * Math.cos(lat2) * sineLon * sineLon;
        return 12_742_000 * Math.asin(Math.min(1, Math.sqrt(a))) <= request.radiusMeters();
    }

    private String searchableText(String value) {
        String ascii = DIACRITICS.matcher(Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))
                .replaceAll("").replace('đ', 'd');
        return WHITESPACE.matcher(ascii).replaceAll(" ").strip();
    }

    public ResolvedPlaceResponse resolve(String externalPlaceId) {
        String id = text(externalPlaceId);
        if (id.length() < 2 || id.length() > 2048) {
            throw PlaceException.invalid("ID địa điểm không hợp lệ.");
        }
        if (id.startsWith(CURATED_ID_PREFIX)) {
            return places.findByProviderAndExternalPlaceId(PlaceProvider.VIGO_CURATED, id)
                    .map(this::toResolvedResponse)
                    .orElseThrow(this::placeNotFound);
        }
        GoongResponse.PlaceDetailResult detail = detailCache.get(id, this::loadGoongDetail);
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

    private GoongResponse.PlaceDetailResult loadGoongDetail(String externalPlaceId) {
        GoongResponse.PlaceDetailResponse response = goong.details(externalPlaceId);
        if ("ZERO_RESULTS".equalsIgnoreCase(response.status()) || "NOT_FOUND".equalsIgnoreCase(response.status())
                || ("OK".equalsIgnoreCase(response.status()) && response.result() == null)) {
            throw placeNotFound();
        }
        if (!"OK".equalsIgnoreCase(response.status())) {
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                    "Dịch vụ bản đồ tạm thời không xử lý được yêu cầu xem chi tiết.");
        }
        return response.result();
    }

    private PlaceException placeNotFound() {
        return new PlaceException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND",
                "Không tìm thấy địa điểm đã chọn. Vui lòng tìm kiếm lại.");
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

    private PlaceSearchResponse.Result toSearchResult(Place place) {
        List<PlaceSearchResponse.Attribution> attributions = place.getProvider() == PlaceProvider.GOONG
                ? BASE_ATTRIBUTIONS
                : List.of(new PlaceSearchResponse.Attribution("ViGo", null));
        List<String> categories = place.getCategories() == null ? List.of()
                : place.getCategories().stream().filter(Objects::nonNull).toList();
        return new PlaceSearchResponse.Result(place.getProvider(), place.getExternalPlaceId(),
                place.getName(), place.getAddress(), place.getLatitude(), place.getLongitude(),
                null, categories, attributions, place.getPriceLevel(), place.getRating());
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

    private record SearchKey(String query, Double latitude, Double longitude,
            Integer radiusMeters, Integer limit) {
    }
}

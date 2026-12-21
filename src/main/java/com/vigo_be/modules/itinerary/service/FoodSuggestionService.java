package com.vigo_be.modules.itinerary.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
import com.vigo_be.modules.itinerary.dto.response.FoodSuggestionItemResponse;
import com.vigo_be.modules.itinerary.dto.response.FoodSuggestionsResponse;
import com.vigo_be.modules.itinerary.dto.response.FoodSuggestionsResponse.AnchorInfo;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.place.repository.PlaceWriteRepository;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripMemberService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
public class FoodSuggestionService {

    private static final int MIN_CURATED_CANDIDATES = 5;
    private static final int MAX_GOONG_DETAIL_REQUESTS = 4;

    private final TripRepository tripRepository;
    private final TripMemberService tripMemberService;
    private final PlaceRepository placeRepository;
    private final PlaceWriteRepository placeWriteRepository;
    private final GoongClient goongClient;
    private final FoodSuggestionScorer scorer;

    private final Cache<GoongSearch, List<Place>> goongCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(5))
            .maximumSize(200)
            .build();

    public FoodSuggestionsResponse getSuggestions(
            String tripId,
            String itemId,
            MealSlot overrideMealSlot,
            int limit,
            int radiusMeters,
            String currentUserId) {
        ObjectId parsedTripId = parseId(tripId, "tripId");
        ObjectId parsedItemId = parseId(itemId, "itemId");
        ObjectId actorId = parseId(currentUserId, "userId");

        Trip trip = tripRepository.findById(parsedTripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi."));
        tripMemberService.requireMember(parsedTripId, actorId);

        ItemMatch located = locateItem(trip, parsedItemId);
        int clampedLimit = Math.max(1, Math.min(20, limit));
        int clampedRadius = Math.max(500, Math.min(25_000, radiusMeters));
        MealSlot targetSlot = overrideMealSlot != null
                ? overrideMealSlot
                : scorer.inferMealSlot(located.item().getStartTime());

        AnchorInfo anchor = resolveAnchor(trip, located.day(), parsedItemId);
        String destinationKey = scorer.normalizeDestinationKey(trip.getDestination());

        List<Place> curated = destinationKey.isEmpty()
                ? List.of()
                : placeRepository.findByDestinationKeyAndIsCuratedLocalTrue(destinationKey);

        Set<String> seenIds = new HashSet<>();
        Set<String> seenExternal = new HashSet<>();
        List<Candidate> allCandidates = new ArrayList<>();
        for (Place place : curated) {
            addCandidate(place, false, anchor, clampedRadius, seenIds, seenExternal, allCandidates);
        }
        long exactCuratedCount = allCandidates.stream().map(Candidate::place)
                .filter(place -> place.getMealSlots() != null && place.getMealSlots().contains(targetSlot))
                .count();

        String warning = null;
        int localCount = allCandidates.size();
        int desiredCurated = clampedLimit < MIN_CURATED_CANDIDATES ? clampedLimit : MIN_CURATED_CANDIDATES;
        int missing = desiredCurated - (int) exactCuratedCount;
        if (missing > 0
                && anchor.latitude() != null
                && anchor.longitude() != null) {
            GoongFetchResult fetched = fetchGoongFallback(new GoongSearch(
                    anchor.latitude(), anchor.longitude(), targetSlot, clampedRadius, missing));
            for (Place place : fetched.places()) {
                addCandidate(place, true, anchor, clampedRadius, seenIds, seenExternal, allCandidates);
            }
            if (fetched.failed()) {
                warning = allCandidates.isEmpty()
                        ? "Dịch vụ bản đồ tạm bận và chưa có gợi ý nội bộ phù hợp."
                        : "Dịch vụ bản đồ tạm bận, đang hiển thị các gợi ý hiện có.";
            }
        }

        List<FoodSuggestionItemResponse> ranked = allCandidates.stream()
                .map(candidate -> scoreCandidate(candidate, anchor.source(), targetSlot, clampedRadius))
                .sorted(Comparator.comparingDouble(FoodSuggestionItemResponse::score).reversed()
                        .thenComparing(FoodSuggestionItemResponse::distanceMeters,
                                Comparator.nullsLast(Long::compareTo))
                        .thenComparing(FoodSuggestionItemResponse::rating,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(FoodSuggestionItemResponse::name, String::compareToIgnoreCase))
                .limit(clampedLimit)
                .toList();

        return new FoodSuggestionsResponse(
                parsedTripId.toHexString(),
                parsedItemId.toHexString(),
                located.item().getTitle(),
                located.item().getStartTime(),
                targetSlot,
                targetSlot.label(),
                destinationKey,
                anchor,
                allCandidates.size() > localCount,
                warning,
                ranked);
    }

    private void addCandidate(Place place, boolean fromGoong, AnchorInfo anchor, int radiusMeters,
            Set<String> seenIds, Set<String> seenExternal, List<Candidate> candidates) {
        if (!isValidPlace(place)) {
            return;
        }
        Long distance = anchor.latitude() == null || anchor.longitude() == null
                ? null
                : scorer.haversineMeters(anchor.latitude(), anchor.longitude(), place.getLatitude(), place.getLongitude());
        if ((distance == null || distance <= radiusMeters) && markSeen(place, seenIds, seenExternal)) {
            candidates.add(new Candidate(place, fromGoong, distance));
        }
    }

    private FoodSuggestionItemResponse scoreCandidate(Candidate candidate, String anchorSource,
            MealSlot targetSlot, int radiusMeters) {
        Place place = candidate.place();
        Long distance = candidate.distanceMeters();
        double score = scorer.computeScore(distance, radiusMeters, place, targetSlot, candidate.fromGoong());
        List<String> reasons = scorer.buildMatchReasons(
                distance, anchorSource, targetSlot, place, candidate.fromGoong());
        return new FoodSuggestionItemResponse(
                place.getId() != null ? place.getId().toHexString() : null,
                place.getExternalPlaceId(),
                place.getProvider(),
                place.getName(),
                place.getAddress(),
                place.getDescription(),
                place.getLatitude(),
                place.getLongitude(),
                place.getRating(),
                place.getPriceLevel(),
                place.getImageUrl(),
                place.getCategories() == null ? List.of() : List.copyOf(place.getCategories()),
                place.getMealSlots() == null ? List.of() : List.copyOf(place.getMealSlots()),
                place.getSpecialties() == null ? List.of() : List.copyOf(place.getSpecialties()),
                Boolean.TRUE.equals(place.getIsCuratedLocal()),
                distance,
                score,
                reasons);
    }

    private GoongFetchResult fetchGoongFallback(GoongSearch search) {
        List<Place> cached = goongCache.getIfPresent(search);
        if (cached != null) {
            return new GoongFetchResult(cached, false);
        }

        List<Place> resolved = new ArrayList<>();
        try {
            GoongResponse.AutocompleteResponse auto = goongClient.autocomplete(
                    search.slot().goongKeyword(), search.latitude(), search.longitude(), search.radiusMeters(), 8);
            if (!"OK".equalsIgnoreCase(auto.status())
                    && !("ZERO_RESULTS".equalsIgnoreCase(auto.status()) && auto.predictions().isEmpty())) {
                throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                        "Goong trả trạng thái tìm kiếm không thành công.");
            }

            Instant now = Instant.now();
            Set<String> attemptedIds = new HashSet<>();
            for (GoongResponse.Prediction prediction : auto.predictions()) {
                if (resolved.size() >= search.limit() || attemptedIds.size() >= MAX_GOONG_DETAIL_REQUESTS) {
                    break;
                }
                if (prediction.placeId() == null || prediction.placeId().isBlank()
                        || !attemptedIds.add(prediction.placeId().strip())) {
                    continue;
                }
                try {
                    Place place = resolveGoongFoodPlace(prediction, search, now);
                    if (place != null) {
                        resolved.add(place);
                    }
                } catch (PlaceException ex) {
                    if (ex.getStatus() != HttpStatus.NOT_FOUND) {
                        throw ex;
                    }
                }
            }
            List<Place> result = List.copyOf(resolved);
            goongCache.put(search, result);
            return new GoongFetchResult(result, false);
        } catch (PlaceException ex) {
            log.warn("Goong food suggestions degraded: {}", ex.getCode());
            return new GoongFetchResult(List.copyOf(resolved), true);
        } catch (RuntimeException ex) {
            log.warn("Goong food suggestions failed: {}", ex.getClass().getSimpleName());
            return new GoongFetchResult(List.copyOf(resolved), true);
        }
    }

    private Place resolveGoongFoodPlace(GoongResponse.Prediction prediction, GoongSearch search, Instant now) {
        String predictedId = prediction.placeId().strip();
        GoongResponse.PlaceDetailResponse response = goongClient.details(predictedId);
        if ("ZERO_RESULTS".equalsIgnoreCase(response.status()) || "NOT_FOUND".equalsIgnoreCase(response.status())) {
            return null;
        }
        if (!"OK".equalsIgnoreCase(response.status())) {
            throw new PlaceException(HttpStatus.BAD_GATEWAY, "PLACES_PROVIDER_ERROR",
                    "Goong trả trạng thái xem chi tiết không thành công.");
        }
        GoongResponse.PlaceDetailResult detail = response.result();
        if (detail == null || detail.geometry() == null || detail.geometry().location() == null) {
            return null;
        }
        Double latitude = detail.geometry().location().lat();
        Double longitude = detail.geometry().location().lng();
        if (!isValidLatLon(latitude, longitude) || scorer.haversineMeters(
                search.latitude(), search.longitude(), latitude, longitude) > search.radiusMeters()) {
            return null;
        }
        Place place = new Place();
        place.setProvider(PlaceProvider.GOONG);
        place.setExternalPlaceId(detail.placeId() == null || detail.placeId().isBlank()
                ? predictedId : detail.placeId().strip());
        place.setName(detail.name() == null || detail.name().isBlank() ? detail.formattedAddress() : detail.name());
        place.setAddress(detail.formattedAddress());
        place.setLatitude(latitude);
        place.setLongitude(longitude);
        place.setCategories(detail.types());
        place.setRating(detail.rating());
        place.setPriceLevel(detail.priceLevel());
        place.setPhone(detail.formattedPhoneNumber());
        place.setWebsite(detail.website());
        place.setOpeningHours(detail.openingHours());
        place.setSourceAttribution("Powered by Goong Maps");
        place.setSourceUrl("https://goong.io/");
        return isValidPlace(place) ? placeWriteRepository.resolve(place, now) : null;
    }

    private AnchorInfo resolveAnchor(Trip trip, ItineraryDay day, ObjectId targetItemId) {
        List<ItineraryItem> items = day.getItems() == null ? List.of() : new ArrayList<>(day.getItems());
        items.sort(Comparator.comparing(ItineraryItem::getOrder, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(ItineraryItem::getStartTime, Comparator.nullsLast(String::compareTo)));

        int targetIdx = -1;
        for (int i = 0; i < items.size(); i++) {
            if (targetItemId.equals(items.get(i).getId())) {
                targetIdx = i;
                break;
            }
        }
        if (targetIdx > 0) {
            List<ObjectId> prevPlaceIds = new ArrayList<>();
            for (int i = targetIdx - 1; i >= 0; i--) {
                if (items.get(i).getPlaceId() != null) {
                    prevPlaceIds.add(items.get(i).getPlaceId());
                }
            }
            if (!prevPlaceIds.isEmpty()) {
                Map<ObjectId, Place> placeMap = new HashMap<>();
                for (Place p : placeRepository.findAllById(prevPlaceIds)) {
                    if (p.getId() != null && isValidLatLon(p.getLatitude(), p.getLongitude())) {
                        placeMap.put(p.getId(), p);
                    }
                }
                for (int i = targetIdx - 1; i >= 0; i--) {
                    ItineraryItem prev = items.get(i);
                    Place p = prev.getPlaceId() == null ? null : placeMap.get(prev.getPlaceId());
                    if (p != null) {
                        return new AnchorInfo(
                                "PREVIOUS_ITEM",
                                prev.getId().toHexString(),
                                p.getName(),
                                p.getLatitude(),
                                p.getLongitude());
                    }
                }
            }
        }
        if (isValidLatLon(trip.getLatitude(), trip.getLongitude())) {
            return new AnchorInfo(
                    "TRIP_CENTER",
                    null,
                    trip.getDestination(),
                    trip.getLatitude(),
                    trip.getLongitude());
        }
        return new AnchorInfo("NONE", null, trip.getDestination(), null, null);
    }

    private ItemMatch locateItem(Trip trip, ObjectId itemId) {
        if (trip.getItineraryDays() != null) {
            for (ItineraryDay day : trip.getItineraryDays()) {
                if (day.getItems() == null) {
                    continue;
                }
                for (ItineraryItem item : day.getItems()) {
                    if (itemId.equals(item.getId())) {
                        return new ItemMatch(day, item);
                    }
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hoạt động trong lịch trình.");
    }

    private boolean markSeen(Place p, Set<String> seenIds, Set<String> seenExternal) {
        if (p.getId() != null && !seenIds.add(p.getId().toHexString())) {
            return false;
        }
        if (p.getExternalPlaceId() != null && !seenExternal.add(p.getProvider() + ":" + p.getExternalPlaceId())) {
            return false;
        }
        return true;
    }

    private boolean isValidPlace(Place p) {
        return p != null && p.getName() != null && !p.getName().isBlank()
                && isValidLatLon(p.getLatitude(), p.getLongitude());
    }

    private boolean isValidLatLon(Double lat, Double lon) {
        return lat != null && lon != null
                && Double.isFinite(lat) && Double.isFinite(lon)
                && Math.abs(lat) <= 90 && Math.abs(lon) <= 180;
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }

    private record ItemMatch(ItineraryDay day, ItineraryItem item) {
    }

    private record Candidate(Place place, boolean fromGoong, Long distanceMeters) {
    }

    private record GoongSearch(double latitude, double longitude, MealSlot slot, int radiusMeters, int limit) {
    }

    private record GoongFetchResult(List<Place> places, boolean failed) {
    }
}

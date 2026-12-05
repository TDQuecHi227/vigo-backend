package com.vigo_be.modules.itinerary.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
    private static final long GOONG_CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final int GOONG_CACHE_MAX_SIZE = 200;

    private final TripRepository tripRepository;
    private final TripMemberService tripMemberService;
    private final PlaceRepository placeRepository;
    private final PlaceWriteRepository placeWriteRepository;
    private final GoongClient goongClient;
    private final FoodSuggestionScorer scorer;

    private final Map<String, CachedGoongResult> goongCache = new ConcurrentHashMap<>();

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

        long exactCuratedCount = curated.stream()
                .filter(p -> p.getMealSlots() != null && p.getMealSlots().contains(targetSlot))
                .count();

        boolean goongFallbackUsed = false;
        String warning = null;
        List<Place> goongCandidates = List.of();

        if (exactCuratedCount < MIN_CURATED_CANDIDATES
                && anchor.latitude() != null
                && anchor.longitude() != null) {
            GoongFetchResult fetched = fetchGoongFallback(
                    anchor.latitude(), anchor.longitude(), targetSlot, clampedRadius,
                    (int) Math.max(2, MIN_CURATED_CANDIDATES - exactCuratedCount));
            goongCandidates = fetched.places();
            goongFallbackUsed = fetched.used();
            warning = fetched.warning();
        }

        Set<String> seenIds = new HashSet<>();
        Set<String> seenExternal = new HashSet<>();
        List<Candidate> allCandidates = new ArrayList<>();

        for (Place p : curated) {
            if (isValidPlace(p) && markSeen(p, seenIds, seenExternal)) {
                allCandidates.add(new Candidate(p, false));
            }
        }
        for (Place p : goongCandidates) {
            if (isValidPlace(p) && markSeen(p, seenIds, seenExternal)) {
                allCandidates.add(new Candidate(p, true));
            }
        }

        List<FoodSuggestionItemResponse> ranked = allCandidates.stream()
                .map(c -> scoreCandidate(c.place(), c.fromGoong(), anchor, targetSlot, clampedRadius))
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
                goongFallbackUsed,
                warning,
                ranked);
    }

    private FoodSuggestionItemResponse scoreCandidate(
            Place place,
            boolean fromGoong,
            AnchorInfo anchor,
            MealSlot targetSlot,
            int radiusMeters) {
        Long distance = (anchor.latitude() != null && anchor.longitude() != null)
                ? scorer.haversineMeters(anchor.latitude(), anchor.longitude(),
                        place.getLatitude(), place.getLongitude())
                : null;
        double score = scorer.computeScore(distance, radiusMeters, place, targetSlot, fromGoong);
        List<String> reasons = scorer.buildMatchReasons(
                distance, anchor.source(), targetSlot, place, fromGoong);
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

    private GoongFetchResult fetchGoongFallback(
            double lat,
            double lon,
            MealSlot slot,
            int radiusMeters,
            int maxResolve) {
        String cacheKey = String.format(Locale.ROOT, "%.3f,%.3f:%s:%d", lat, lon, slot.name(), radiusMeters);
        long nowMs = System.currentTimeMillis();
        CachedGoongResult cached = goongCache.get(cacheKey);
        if (cached != null && nowMs - cached.cachedAtMs() < GOONG_CACHE_TTL_MS) {
            return new GoongFetchResult(cached.places(), !cached.places().isEmpty(), null);
        }

        try {
            GoongResponse.AutocompleteResponse auto = goongClient.autocomplete(
                    slot.goongKeyword(), lat, lon, radiusMeters, 8);
            List<Place> resolved = new ArrayList<>();
            Instant now = Instant.now();
            for (GoongResponse.Prediction prediction : auto.predictions()) {
                if (resolved.size() >= maxResolve) {
                    break;
                }
                if (prediction == null || prediction.placeId() == null || prediction.placeId().isBlank()) {
                    continue;
                }
                try {
                    GoongResponse.PlaceDetailResponse detailResp = goongClient.details(prediction.placeId());
                    GoongResponse.PlaceDetailResult detail = detailResp == null ? null : detailResp.result();
                    if (detail == null || detail.geometry() == null || detail.geometry().location() == null) {
                        continue;
                    }
                    Double dLat = detail.geometry().location().lat();
                    Double dLon = detail.geometry().location().lng();
                    if (!isValidLatLon(dLat, dLon)) {
                        continue;
                    }
                    Place p = new Place();
                    p.setProvider(PlaceProvider.GOONG);
                    p.setExternalPlaceId(detail.placeId() != null ? detail.placeId() : prediction.placeId());
                    p.setName(detail.name() != null ? detail.name() : detail.formattedAddress());
                    p.setAddress(detail.formattedAddress());
                    p.setLatitude(dLat);
                    p.setLongitude(dLon);
                    p.setCategories(detail.types());
                    p.setRating(detail.rating());
                    p.setPriceLevel(detail.priceLevel());
                    p.setPhone(detail.formattedPhoneNumber());
                    p.setWebsite(detail.website());
                    p.setOpeningHours(detail.openingHours());
                    p.setSourceAttribution("Powered by Goong Maps");
                    p.setSourceUrl("https://goong.io/");
                    resolved.add(placeWriteRepository.resolve(p, now));
                } catch (RuntimeException singleEx) {
                    log.debug("Skipping Goong place detail {}: {}", prediction.placeId(), singleEx.getMessage());
                }
            }
            if (goongCache.size() >= GOONG_CACHE_MAX_SIZE) {
                goongCache.clear();
            }
            goongCache.put(cacheKey, new CachedGoongResult(List.copyOf(resolved), nowMs));
            return new GoongFetchResult(resolved, !resolved.isEmpty(), null);
        } catch (PlaceException ex) {
            log.warn("Goong fallback degraded ({}): {}", ex.getCode(), ex.getMessage());
            return new GoongFetchResult(List.of(), false,
                    "Dịch vụ bản đồ tạm bận, đang hiển thị danh sách gợi ý nội bộ.");
        } catch (RuntimeException ex) {
            log.warn("Goong fallback failed: {}", ex.getMessage());
            return new GoongFetchResult(List.of(), false,
                    "Dịch vụ bản đồ tạm bận, đang hiển thị danh sách gợi ý nội bộ.");
        }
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

    private record Candidate(Place place, boolean fromGoong) {
    }

    private record CachedGoongResult(List<Place> places, long cachedAtMs) {
    }

    private record GoongFetchResult(List<Place> places, boolean used, String warning) {
    }
}

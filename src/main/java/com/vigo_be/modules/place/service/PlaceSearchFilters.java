package com.vigo_be.modules.place.service;

import com.vigo_be.modules.place.dto.request.PlaceSearchRequest;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.PlaceCategory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class PlaceSearchFilters {
    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY;
    private static final Set<String> GENERIC_TYPES = Set.of("site", "establishment", "point_of_interest");
    private static final Map<PlaceCategory, Set<String>> PROVIDER_TYPES = Map.of(
            PlaceCategory.FOOD, Set.of("food", "restaurant", "cafe", "bakery", "bar",
                    "meal_delivery", "meal_takeaway"),
            PlaceCategory.SIGHTSEEING, Set.of("tourist_attraction", "museum", "park",
                    "historical_landmark", "place_of_worship", "church", "buddhist_temple", "hindu_temple"),
            PlaceCategory.ACCOMMODATION, Set.of("lodging", "hotel", "hostel", "guest_house",
                    "homestay", "resort_hotel", "motel", "campground"),
            PlaceCategory.ENTERTAINMENT, Set.of("amusement_park", "movie_theater", "zoo",
                    "aquarium", "night_club", "bowling_alley", "stadium"),
            PlaceCategory.SHOPPING, Set.of("shopping_mall", "store", "market", "supermarket",
                    "department_store", "convenience_store", "clothing_store"),
            PlaceCategory.TRANSPORT, Set.of("bus_station", "bus_stop", "train_station",
                    "subway_station", "transit_station", "airport", "car_rental", "ferry_terminal"));

    private PlaceSearchFilters() {
    }

    static boolean matchesKnownFields(Place place, PlaceSearchRequest request) {
        if (request.category() != null && hasCategories(place, request.category())
                && !matchesCategory(place, request.category())) {
            return false;
        }
        if (request.priceLevel() != null && place.getPriceLevel() != null
                && !request.priceLevel().equals(place.getPriceLevel())) {
            return false;
        }
        if (request.minRating() != null && hasRating(place) && place.getRating() < request.minRating()) {
            return false;
        }
        return request.openAt() == null || !hasOpeningHours(place) || isOpen(place, request.openAt());
    }

    static boolean hasRequiredFields(Place place, PlaceSearchRequest request) {
        return (request.category() == null || hasCategories(place, request.category()))
                && (request.priceLevel() == null || place.getPriceLevel() != null)
                && (request.minRating() == null || hasRating(place))
                && (request.openAt() == null || hasOpeningHours(place));
    }

    private static boolean hasCategories(Place place, PlaceCategory category) {
        return normalizedTypes(place).stream()
                .anyMatch(type -> category == PlaceCategory.OTHER || !GENERIC_TYPES.contains(type));
    }

    private static boolean hasRating(Place place) {
        Double rating = place.getRating();
        return rating != null && Double.isFinite(rating) && rating >= 0 && rating <= 5;
    }

    private static boolean matchesCategory(Place place, PlaceCategory category) {
        List<String> tags = normalizedTypes(place);
        if (category == PlaceCategory.OTHER) {
            return tags.stream().noneMatch(type -> PROVIDER_TYPES.values().stream()
                    .anyMatch(known -> known.contains(type))
                    || PROVIDER_TYPES.keySet().stream().anyMatch(known -> known.name().equalsIgnoreCase(type)));
        }
        return tags.stream().anyMatch(type -> category.name().equalsIgnoreCase(type)
                || PROVIDER_TYPES.get(category).contains(type));
    }

    private static List<String> normalizedTypes(Place place) {
        return place.getCategories() == null ? List.of() : place.getCategories().stream()
                .filter(type -> type != null && !type.isBlank())
                .map(type -> type.strip().toLowerCase(Locale.ROOT))
                .toList();
    }

    private static boolean hasOpeningHours(Place place) {
        return openingPeriods(place).stream().anyMatch(period -> period != null);
    }

    private static boolean isOpen(Place place, LocalDateTime at) {
        int minuteOfWeek = at.getDayOfWeek().getValue() % 7 * MINUTES_PER_DAY
                + at.getHour() * 60 + at.getMinute();
        return openingPeriods(place).stream().anyMatch(period -> period != null && period.contains(minuteOfWeek));
    }

    private static List<OpeningPeriod> openingPeriods(Place place) {
        if (!(place.getOpeningHours() instanceof Map<?, ?> map)
                || !(map.get("periods") instanceof List<?> periods)) {
            return List.of();
        }
        return periods.stream().map(period -> openingPeriod(period, periods.size() == 1)).toList();
    }

    private static OpeningPeriod openingPeriod(Object rawPeriod, boolean singlePeriod) {
        if (!(rawPeriod instanceof Map<?, ?> period)) {
            return null;
        }
        Integer start = minuteOfWeek(period.get("open"));
        if (start == null) {
            return null;
        }
        Integer end = minuteOfWeek(period.get("close"));
        // Lịch tuần dùng Chủ nhật 00:00 và không có điểm đóng để biểu diễn mở 24/7.
        if (end == null) {
            return singlePeriod && start == 0 && period.get("close") == null
                    ? new OpeningPeriod(0, MINUTES_PER_WEEK) : null;
        }
        if (start.equals(end)) {
            return null;
        }
        return new OpeningPeriod(start, end < start ? end + MINUTES_PER_WEEK : end);
    }

    private static Integer minuteOfWeek(Object rawPoint) {
        if (!(rawPoint instanceof Map<?, ?> point) || !(point.get("day") instanceof Number day)
                || !(point.get("time") instanceof String time) || !time.matches("[0-9]{4}")) {
            return null;
        }
        int hour = Integer.parseInt(time.substring(0, 2));
        int minute = Integer.parseInt(time.substring(2));
        if (day.intValue() != day.doubleValue() || day.intValue() < 0 || day.intValue() > 6
                || hour > 23 || minute > 59) {
            return null;
        }
        return day.intValue() * MINUTES_PER_DAY + hour * 60 + minute;
    }

    private record OpeningPeriod(int start, int end) {
        boolean contains(int minuteOfWeek) {
            int minute = minuteOfWeek < start ? minuteOfWeek + MINUTES_PER_WEEK : minuteOfWeek;
            return minute >= start && minute < end;
        }
    }
}

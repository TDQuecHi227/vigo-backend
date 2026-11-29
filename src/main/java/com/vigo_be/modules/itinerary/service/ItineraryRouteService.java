package com.vigo_be.modules.itinerary.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
import com.vigo_be.infrastructure.integration.maps.PolylineDecoder;
import com.vigo_be.modules.itinerary.dto.response.RouteCoordinate;
import com.vigo_be.modules.itinerary.dto.response.RouteLegResponse;
import com.vigo_be.modules.itinerary.dto.response.RouteResponse;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.service.TripService;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ItineraryRouteService {
    private static final Set<String> SUPPORTED_VEHICLES = Set.of("car", "bike", "taxi", "truck", "hd");

    private final TripService tripService;
    private final PlaceRepository placeRepository;
    private final GoongClient goongClient;

    public RouteResponse getDayRoute(String tripId, int dayNumber, String vehicle, String currentUserId) {
        String normalizedVehicle = normalizeVehicle(vehicle);
        if (dayNumber < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số thứ tự ngày phải lớn hơn hoặc bằng 1.");
        }

        TripResponse trip = tripService.getTripById(tripId, currentUserId);
        List<ItineraryDayResponse> days = trip.getItineraryDays();
        if (days == null || dayNumber > days.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ngày lịch trình.");
        }

        List<ItineraryItemResponse> items = days.get(dayNumber - 1).getItems();
        if (items == null || items.isEmpty()) {
            return emptyRoute(trip.getId(), dayNumber, normalizedVehicle);
        }

        List<ItineraryItemResponse> sortedItems = items.stream()
                .sorted(Comparator.comparing(ItineraryItemResponse::getOrder,
                        Comparator.nullsLast(Integer::compareTo)))
                .toList();

        List<ObjectId> placeIds = sortedItems.stream()
                .map(ItineraryItemResponse::getPlaceId)
                .filter(id -> id != null && ObjectId.isValid(id))
                .map(ObjectId::new)
                .distinct()
                .toList();
        if (placeIds.isEmpty()) {
            return emptyRoute(trip.getId(), dayNumber, normalizedVehicle);
        }

        Map<String, Place> placesById = new HashMap<>();
        for (Place place : placeRepository.findAllById(placeIds)) {
            if (place.getId() != null && hasValidCoordinates(place)) {
                placesById.put(place.getId().toHexString(), place);
            }
        }

        List<RouteStop> stops = new ArrayList<>();
        for (ItineraryItemResponse item : sortedItems) {
            if (item.getPlaceId() != null && placesById.containsKey(item.getPlaceId())) {
                stops.add(new RouteStop(item, placesById.get(item.getPlaceId())));
            }
        }

        if (stops.size() < 2) {
            return emptyRoute(trip.getId(), dayNumber, normalizedVehicle);
        }

        List<RouteLegResponse> legs = new ArrayList<>();
        List<RouteCoordinate> fullPolyline = new ArrayList<>();
        long totalDistanceMeters = 0L;
        long totalDurationSeconds = 0L;

        for (int i = 0; i < stops.size() - 1; i++) {
            RouteStop from = stops.get(i);
            RouteStop to = stops.get(i + 1);
            GoongResponse.DirectionResponse direction = goongClient.direction(
                    from.place().getLatitude(),
                    from.place().getLongitude(),
                    to.place().getLatitude(),
                    to.place().getLongitude(),
                    normalizedVehicle);

            GoongResponse.Route route = direction.routes().stream()
                    .findFirst()
                    .orElseThrow(() -> new PlaceException(HttpStatus.BAD_GATEWAY, "ROUTE_NOT_FOUND",
                            "Không tìm thấy tuyến đường phù hợp giữa các địa điểm."));

            long legDistance = 0L;
            long legDuration = 0L;
            for (GoongResponse.Leg leg : route.legs()) {
                if (leg.distance() != null && leg.distance().value() != null) {
                    legDistance += leg.distance().value();
                }
                if (leg.duration() != null && leg.duration().value() != null) {
                    legDuration += leg.duration().value();
                }
            }

            String encoded = route.overviewPolyline() == null ? null : route.overviewPolyline().points();
            List<RouteCoordinate> legPolyline = PolylineDecoder.decode(encoded).stream()
                    .map(point -> new RouteCoordinate(point.latitude(), point.longitude()))
                    .toList();

            appendDeduplicated(fullPolyline, legPolyline);
            totalDistanceMeters += legDistance;
            totalDurationSeconds += legDuration;

            legs.add(new RouteLegResponse(
                    from.item().getId(),
                    to.item().getId(),
                    from.place().getId().toHexString(),
                    to.place().getId().toHexString(),
                    legDistance,
                    legDuration,
                    legPolyline));
        }

        return new RouteResponse(
                trip.getId(),
                dayNumber,
                normalizedVehicle,
                totalDistanceMeters,
                totalDurationSeconds,
                List.copyOf(legs),
                List.copyOf(fullPolyline));
    }

    private String normalizeVehicle(String vehicle) {
        String normalized = (vehicle == null || vehicle.isBlank())
                ? "car"
                : vehicle.strip().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_VEHICLES.contains(normalized)) {
            throw PlaceException.invalid("Phương tiện định tuyến không hợp lệ (hỗ trợ: car, bike, taxi, truck, hd).");
        }
        return normalized;
    }

    private boolean hasValidCoordinates(Place place) {
        return place.getLatitude() != null && Double.isFinite(place.getLatitude())
                && Math.abs(place.getLatitude()) <= 90
                && place.getLongitude() != null && Double.isFinite(place.getLongitude())
                && Math.abs(place.getLongitude()) <= 180;
    }

    private void appendDeduplicated(List<RouteCoordinate> target, List<RouteCoordinate> legPoints) {
        for (RouteCoordinate point : legPoints) {
            if (target.isEmpty() || !target.get(target.size() - 1).equals(point)) {
                target.add(point);
            }
        }
    }

    private RouteResponse emptyRoute(String tripId, int dayNumber, String vehicle) {
        return new RouteResponse(tripId, dayNumber, vehicle, 0L, 0L, List.of(), List.of());
    }

    private record RouteStop(ItineraryItemResponse item, Place place) {
    }
}

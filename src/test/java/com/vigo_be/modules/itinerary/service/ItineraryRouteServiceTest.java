package com.vigo_be.modules.itinerary.service;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
import com.vigo_be.modules.itinerary.dto.response.RouteResponse;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.service.TripService;
import java.util.List;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ItineraryRouteServiceTest {

    @Mock private TripService trips;
    @Mock private PlaceRepository places;
    @Mock private GoongClient goong;
    @InjectMocks private ItineraryRouteService service;

    @Test
    void rejectsUnsupportedVehicleBeforeLoadingTripOrCallingGoong() {
        PlaceException exception = assertThrows(PlaceException.class,
                () -> service.getDayRoute("trip", 1, "spaceship", "user"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verifyNoInteractions(trips, places, goong);
    }

    @Test
    void rejectsNonPositiveDayNumberBeforeLoadingTrip() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getDayRoute("trip", 0, "car", "user"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, places, goong);
    }

    @Test
    void calculatesRouteForOrderedPlacesAndNormalizesVehicle() {
        ObjectId firstPlaceId = new ObjectId("64b0000000000000000000f1");
        ObjectId secondPlaceId = new ObjectId("64b0000000000000000000f2");
        ObjectId firstItemId = new ObjectId("64b0000000000000000000f3");
        ObjectId secondItemId = new ObjectId("64b0000000000000000000f4");
        TripResponse trip = tripWithItems(item(firstItemId, firstPlaceId, 2), item(secondItemId, secondPlaceId, 1));
        Place firstPlace = place(firstPlaceId, 10.0, 106.0);
        Place secondPlace = place(secondPlaceId, 11.0, 107.0);
        GoongResponse.Leg firstLeg = new GoongResponse.Leg(
                new GoongResponse.TextValue("1 km", 1000L),
                new GoongResponse.TextValue("5 mins", 300L), null, null, null, null);
        GoongResponse.Leg secondLeg = new GoongResponse.Leg(null, null, null, null, null, null);
        GoongResponse.Route goongRoute = new GoongResponse.Route(List.of(firstLeg, secondLeg), null, "route");
        when(trips.getTripById("trip", "user")).thenReturn(trip);
        when(places.findAllById(anyList())).thenReturn(List.of(firstPlace, secondPlace));
        when(goong.direction(11.0, 107.0, 10.0, 106.0, "bike"))
                .thenReturn(new GoongResponse.DirectionResponse(List.of(goongRoute), "OK"));

        RouteResponse response = service.getDayRoute("trip", 1, " BIKE ", "user");

        assertEquals("bike", response.vehicle());
        assertEquals(1000L, response.totalDistanceMeters());
        assertEquals(300L, response.totalDurationSeconds());
        assertEquals(secondItemId.toHexString(), response.legs().getFirst().fromItemId());
        assertEquals(firstItemId.toHexString(), response.legs().getFirst().toItemId());
    }

    @Test
    void returnsEmptyRouteForDayWithoutPlaces() {
        TripResponse trip = tripWithItems();
        when(trips.getTripById("trip", "user")).thenReturn(trip);

        RouteResponse response = service.getDayRoute("trip", 1, null, "user");

        assertEquals("car", response.vehicle());
        assertEquals(0L, response.totalDistanceMeters());
        assertEquals(List.of(), response.legs());
        verifyNoInteractions(places, goong);
    }

    private TripResponse tripWithItems(ItineraryItemResponse... items) {
        ItineraryDayResponse day = new ItineraryDayResponse();
        day.setItems(List.of(items));
        TripResponse trip = new TripResponse();
        trip.setId("trip");
        trip.setItineraryDays(List.of(day));
        return trip;
    }

    private ItineraryItemResponse item(ObjectId itemId, ObjectId placeId, int order) {
        ItineraryItemResponse item = new ItineraryItemResponse();
        item.setId(itemId.toHexString());
        item.setPlaceId(placeId.toHexString());
        item.setOrder(order);
        return item;
    }

    private Place place(ObjectId id, double latitude, double longitude) {
        Place place = new Place();
        place.setId(id);
        place.setLatitude(latitude);
        place.setLongitude(longitude);
        return place;
    }
}

package com.vigo_be.modules.itinerary.service;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.trip.service.TripService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
}

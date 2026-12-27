package com.vigo_be.modules.itinerary.service;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.infrastructure.integration.maps.GoongResponse;
import com.vigo_be.modules.itinerary.dto.response.FoodSuggestionsResponse;
import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.place.repository.PlaceWriteRepository;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripMemberService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FoodSuggestionServiceTest {

    private static final String TRIP_ID = "64b0000000000000000000a1";
    private static final String ITEM_ID = "64b0000000000000000000a2";
    private static final String USER_ID = "64b0000000000000000000a3";

    @Mock private TripRepository trips;
    @Mock private TripMemberService members;
    @Mock private PlaceRepository places;
    @Mock private PlaceWriteRepository placeWrites;
    @Mock private GoongClient goong;

    private FoodSuggestionService service;

    @BeforeEach
    void setUp() {
        service = new FoodSuggestionService(trips, members, places, placeWrites, goong,
                new FoodSuggestionScorer());
    }

    @Test
    void rejectsInvalidTripIdBeforeAccessingRepositories() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getSuggestions("bad-trip", ITEM_ID, null, 5, 5_000, USER_ID));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(trips, never()).findById(any());
    }

    @Test
    void returnsNotFoundWhenTripDoesNotExist() {
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getSuggestions(TRIP_ID, ITEM_ID, null, 5, 5_000, USER_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(members, never()).requireMember(any(), any());
    }

    @Test
    void rejectsItemThatIsNotInTheTripItinerary() {
        Trip trip = tripWithItem();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getSuggestions(TRIP_ID, "64b0000000000000000000ff", null, 5, 5_000, USER_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(members).requireMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID));
        verify(places, never()).findByDestinationKeyAndIsCuratedLocalTrue(any());
    }

    @Test
    void ranksCuratedPlacesAndUsesTheTripCenterWhenEnoughLocalMatchesExist() {
        Trip trip = tripWithItem();
        List<Place> curated = List.of(
                curatedPlace("64b0000000000000000000b1", "Cafe C"),
                curatedPlace("64b0000000000000000000b2", "Cafe A"),
                curatedPlace("64b0000000000000000000b3", "Cafe B"));
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(places.findByDestinationKeyAndIsCuratedLocalTrue("lam-dong")).thenReturn(curated);

        FoodSuggestionsResponse response = service.getSuggestions(TRIP_ID, ITEM_ID, MealSlot.LUNCH,
                3, 5_000, USER_ID);

        assertEquals("lam-dong", response.destinationKey());
        assertEquals(MealSlot.LUNCH, response.mealSlot());
        assertEquals("TRIP_CENTER", response.anchor().source());
        assertFalse(response.goongFallbackUsed());
        assertEquals(List.of("Cafe A", "Cafe B", "Cafe C"),
                response.suggestions().stream().map(item -> item.name()).toList());
        verify(goong, never()).autocomplete(any(), any(), any(), any(), any());
    }

    @Test
    void usesGoongFallbackAndPersistsAValidNearbyPlace() {
        Trip trip = tripWithItem();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(places.findByDestinationKeyAndIsCuratedLocalTrue("lam-dong")).thenReturn(List.of());
        when(goong.autocomplete(any(), eq(10.0), eq(106.0), eq(5_000), eq(8)))
                .thenReturn(new GoongResponse.AutocompleteResponse(
                        List.of(new GoongResponse.Prediction("goong-place-1", "Cafe", null, List.of())), "OK"));
        GoongResponse.PlaceDetailResult detail = new GoongResponse.PlaceDetailResult(
                "goong-place-1", "Goong Cafe", "Da Lat", new GoongResponse.Geometry(
                        new GoongResponse.Location(10.0, 106.0)), List.of("restaurant"), 4.7, 2,
                null, null, null);
        when(goong.details("goong-place-1"))
                .thenReturn(new GoongResponse.PlaceDetailResponse(detail, "OK"));
        when(placeWrites.resolve(any(Place.class), any(Instant.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        FoodSuggestionsResponse response = service.getSuggestions(TRIP_ID, ITEM_ID, MealSlot.LUNCH,
                1, 5_000, USER_ID);

        assertTrue(response.goongFallbackUsed());
        assertEquals(1, response.suggestions().size());
        assertEquals("Goong Cafe", response.suggestions().get(0).name());
        assertEquals("goong-place-1", response.suggestions().get(0).externalPlaceId());
        assertNotNull(response.suggestions().get(0).distanceMeters());
        verify(placeWrites).resolve(any(Place.class), any(Instant.class));
    }

    @Test
    void returnsWarningWhenGoongSearchFailsAndThereAreNoCuratedMatches() {
        Trip trip = tripWithItem();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(places.findByDestinationKeyAndIsCuratedLocalTrue("lam-dong")).thenReturn(List.of());
        when(goong.autocomplete(any(), any(), any(), any(), any()))
                .thenReturn(new GoongResponse.AutocompleteResponse(List.of(), "REQUEST_DENIED"));

        FoodSuggestionsResponse response = service.getSuggestions(TRIP_ID, ITEM_ID, MealSlot.LUNCH,
                1, 5_000, USER_ID);

        assertTrue(response.suggestions().isEmpty());
        assertFalse(response.goongFallbackUsed());
        assertTrue(response.warning().contains("bản đồ"));
        verify(placeWrites, never()).resolve(any(Place.class), any(Instant.class));
    }

    private Trip tripWithItem() {
        ItineraryItem item = new ItineraryItem();
        item.setId(new ObjectId(ITEM_ID));
        item.setTitle("Ăn trưa");
        item.setStartTime("12:00");
        item.setOrder(1);

        ItineraryDay day = new ItineraryDay();
        day.setId(new ObjectId("64b0000000000000000000a4"));
        day.setDate(Instant.parse("2026-12-26T00:00:00Z"));
        day.setItems(List.of(item));

        Trip trip = new Trip();
        trip.setId(new ObjectId(TRIP_ID));
        trip.setDestination("Đà Lạt");
        trip.setLatitude(10.0);
        trip.setLongitude(106.0);
        trip.setItineraryDays(List.of(day));
        return trip;
    }

    private Place curatedPlace(String id, String name) {
        Place place = new Place();
        place.setId(new ObjectId(id));
        place.setProvider(Place.PlaceProvider.VIGO_CURATED);
        place.setIsCuratedLocal(true);
        place.setName(name);
        place.setLatitude(10.0);
        place.setLongitude(106.0);
        place.setMealSlots(List.of(MealSlot.LUNCH));
        return place;
    }
}

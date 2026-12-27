package com.vigo_be.modules.itinerary.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripItineraryAccessTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b0000000000000000000e1");
    private static final ObjectId ITEM_ID = new ObjectId("64b0000000000000000000e2");
    private static final ObjectId ACTOR_ID = new ObjectId("64b0000000000000000000e3");
    private static final ObjectId PLACE_ID = new ObjectId("64b0000000000000000000e4");

    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @Mock private TripItineraryWriteRepository writes;
    @Mock private TripCollaborationGuard guard;
    @Mock private PlaceLookup places;
    @Mock private TripEventPublisher events;
    @InjectMocks private TripItineraryAccess access;

    @Test
    void returnsItemSnapshotForReadableMember() {
        Trip trip = tripWithItem();
        when(members.findByTripIdAndUserId(TRIP_ID, ACTOR_ID))
                .thenReturn(Optional.of(member(TripMember.TripRole.VIEWER)));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));

        var result = access.requireReadableItem(TRIP_ID, ITEM_ID, ACTOR_ID);

        assertEquals(TRIP_ID, result.getTripId());
        assertEquals(ITEM_ID, result.getItemId());
        assertEquals(1L, result.getVersion());
    }

    @Test
    void rejectsViewerWhenRequestingWritableItem() {
        when(members.findByTripIdAndUserId(TRIP_ID, ACTOR_ID))
                .thenReturn(Optional.of(member(TripMember.TripRole.VIEWER)));

        assertThrows(InteractionException.class,
                () -> access.requireWritableItem(TRIP_ID, ITEM_ID, ACTOR_ID));
        verify(trips, never()).findById(any());
    }

    @Test
    void reportsMissingItineraryItem() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        when(members.findByTripIdAndUserId(TRIP_ID, ACTOR_ID))
                .thenReturn(Optional.of(member(TripMember.TripRole.MEMBER)));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));

        InteractionException exception = assertThrows(InteractionException.class,
                () -> access.requireReadableItem(TRIP_ID, ITEM_ID, ACTOR_ID));

        assertEquals("ITEM_NOT_FOUND", exception.getCode());
    }

    @Test
    void confirmsPlaceAndIncrementsItemVersionUsingCurrentTripVersion() {
        Trip trip = tripWithItem();
        trip.setCollaborationVersion(4L);
        ItineraryItem item = trip.getItineraryDays().getFirst().getItems().getFirst();
        when(members.findByTripIdAndUserId(TRIP_ID, ACTOR_ID))
                .thenReturn(Optional.of(member(TripMember.TripRole.ORGANIZER)));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(writes.saveSchedule(eq(trip), eq(4L), any(Instant.class))).thenReturn(true);

        var result = access.confirmPlace(TRIP_ID, ITEM_ID, ACTOR_ID, PLACE_ID, 1L);

        assertEquals(PLACE_ID, result.getPlaceId());
        assertEquals(2L, result.getVersion());
        assertEquals(4L, trip.getCollaborationVersion());
        verify(writes).saveSchedule(eq(trip), eq(4L), any(Instant.class));
        verify(places).requireSelectedPlace(PLACE_ID);
        verify(guard).acquire(TRIP_ID);
        verify(events).publishAfterCommit(any());
    }

    @Test
    void reportsConflictWhenScheduleVersionWasChanged() {
        Trip trip = tripWithItem();
        when(members.findByTripIdAndUserId(TRIP_ID, ACTOR_ID))
                .thenReturn(Optional.of(member(TripMember.TripRole.ORGANIZER)));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(writes.saveSchedule(eq(trip), eq(null), any(Instant.class))).thenReturn(false);

        InteractionException exception = assertThrows(InteractionException.class,
                () -> access.confirmPlace(TRIP_ID, ITEM_ID, ACTOR_ID, PLACE_ID, 1L));

        assertEquals("VERSION_CONFLICT", exception.getCode());
        verify(events, never()).publishAfterCommit(any());
    }

    private Trip tripWithItem() {
        ItineraryItem item = new ItineraryItem();
        item.setId(ITEM_ID);
        item.setVersion(1L);
        ItineraryDay day = new ItineraryDay();
        day.setItems(List.of(item));
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setItineraryDays(List.of(day));
        return trip;
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b0000000000000000000e5"));
        member.setTripId(TRIP_ID);
        member.setUserId(ACTOR_ID);
        member.setRole(role);
        return member;
    }
}

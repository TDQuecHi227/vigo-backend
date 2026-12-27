package com.vigo_be.modules.trip.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.itinerary.service.ItineraryPreviewTokenService;
import com.vigo_be.modules.itinerary.service.ItinerarySchedule;
import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
import com.vigo_be.modules.trip.dto.request.UpdateTripRequest;
import com.vigo_be.modules.trip.dto.request.TripDateRangePreviewRequest;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.bson.types.ObjectId;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    private static final String USER_ID = "64b000000000000000000092";
    private static final String TRIP_ID = "64b000000000000000000093";

    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @Mock private TripMemberService memberService;
    @Mock private TripMapper mapper;
    @Mock private ItinerarySchedule schedule;
    @Mock private TripItineraryWriteRepository itineraryWrites;
    @Mock private TripCollaborationGuard guard;
    @Mock private InteractionCleanup interactionCleanup;
    @Mock private TripDataCleanup tripDataCleanup;
    @Mock private TripEventPublisher events;
    @Mock private ItineraryPreviewTokenService previewTokens;
    @InjectMocks private TripService service;

    @Test
    void rejectsInvalidUserIdBeforeListingTrips() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getTrips("bad-user", PageRequest.of(0, 10)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, members, memberService, mapper, schedule, itineraryWrites,
                guard, interactionCleanup, tripDataCleanup, events, previewTokens);
    }

    @Test
    void rejectsInvalidTripIdBeforeCheckingMembership() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getTripById("bad-trip", "64b000000000000000000091"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, members, memberService, mapper, schedule, itineraryWrites,
                guard, interactionCleanup, events, previewTokens);
    }

    @Test
    void createsTripWithGeneratedDaysAndOrganizerMembership() {
        Instant start = Instant.parse("2026-12-20T00:00:00Z");
        Instant end = Instant.parse("2026-12-21T00:00:00Z");
        CreateTripRequest request = new CreateTripRequest();
        request.setName("  Weekend trip  ");
        request.setDestination("  Da Nang  ");
        request.setStartDate(start);
        request.setEndDate(end);
        List<ItineraryDay> days = List.of(new ItineraryDay());
        when(schedule.createDays(start, end)).thenReturn(days);
        when(trips.save(any(Trip.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toResponse(any(Trip.class), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(new com.vigo_be.modules.trip.dto.response.TripResponse());

        service.createTrip(USER_ID, request);

        var tripCaptor = org.mockito.ArgumentCaptor.forClass(Trip.class);
        verify(trips).save(tripCaptor.capture());
        Trip savedTrip = tripCaptor.getValue();
        assertEquals("Weekend trip", savedTrip.getName());
        assertEquals("Da Nang", savedTrip.getDestination());
        assertEquals(days, savedTrip.getItineraryDays());
        assertEquals(0L, savedTrip.getCollaborationVersion());
        assertNotNull(savedTrip.getId());
        var memberCaptor = org.mockito.ArgumentCaptor.forClass(TripMember.class);
        verify(members).save(memberCaptor.capture());
        assertEquals(TripMember.TripRole.ORGANIZER, memberCaptor.getValue().getRole());
        assertEquals(new ObjectId(USER_ID), memberCaptor.getValue().getUserId());
        verify(schedule, times(1)).createDays(start, end);
    }

    @Test
    void returnsEmptyPageWhenUserHasNoTripMemberships() {
        var pageable = PageRequest.of(0, 10);
        when(members.findByUserId(new ObjectId(USER_ID))).thenReturn(List.of());

        var result = service.getTrips(USER_ID, pageable);

        assertEquals(0, result.getTotalElements());
        verify(trips, never()).findByIdIn(anyCollection(), any());
    }

    @Test
    void listsTripsAndMapsOrganizerRoleForEachMembership() {
        var pageable = PageRequest.of(0, 10);
        Trip organizerTrip = trip("64b000000000000000000094", "Organizer trip");
        Trip memberTrip = trip("64b000000000000000000095", "Member trip");
        TripMember organizerMembership = membership(organizerTrip.getId(), TripMember.TripRole.ORGANIZER);
        TripMember regularMembership = membership(memberTrip.getId(), TripMember.TripRole.MEMBER);
        when(members.findByUserId(new ObjectId(USER_ID)))
                .thenReturn(List.of(organizerMembership, regularMembership));
        when(trips.findByIdIn(anyCollection(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(organizerTrip, memberTrip), pageable, 2));
        when(mapper.toResponse(any(Trip.class), any(Boolean.class))).thenReturn(new TripResponse());

        var result = service.getTrips(USER_ID, pageable);

        assertEquals(2, result.getTotalElements());
        verify(mapper).toResponse(organizerTrip, true);
        verify(mapper).toResponse(memberTrip, false);
    }

    @Test
    void updatesTripDetailsWithoutRebuildingDaysWhenDatesStayTheSame() {
        Instant start = Instant.parse("2026-12-20T00:00:00Z");
        Instant end = Instant.parse("2026-12-21T00:00:00Z");
        Trip trip = trip(TRIP_ID, "Old name");
        trip.setDestination("Old destination");
        trip.setStartDate(start);
        trip.setEndDate(end);
        trip.setCollaborationVersion(4L);
        UpdateTripRequest request = new UpdateTripRequest();
        request.setExpectedCollaborationVersion(4L);
        request.setName("  New name  ");
        request.setDestination("  New destination  ");
        TripResponse expected = new TripResponse();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(itineraryWrites.saveTripDetails(eq(trip), eq(4L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(trip, true)).thenReturn(expected);

        TripResponse response = service.updateTrip(TRIP_ID, USER_ID, request);

        assertEquals(expected, response);
        assertEquals("New name", trip.getName());
        assertEquals("New destination", trip.getDestination());
        verify(guard).acquire(new ObjectId(TRIP_ID));
        verify(schedule, never()).rebaseDays(any(), any(), any());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void rejectsTripUpdateWhenCollaborationVersionIsStale() {
        Trip trip = trip(TRIP_ID, "Trip");
        trip.setStartDate(Instant.parse("2026-12-20T00:00:00Z"));
        trip.setEndDate(Instant.parse("2026-12-21T00:00:00Z"));
        trip.setCollaborationVersion(4L);
        UpdateTripRequest request = new UpdateTripRequest();
        request.setExpectedCollaborationVersion(3L);
        request.setName("Changed name");
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));

        var exception = assertThrows(com.vigo_be.modules.itinerary.exception.ItineraryConflictException.class,
                () -> service.updateTrip(TRIP_ID, USER_ID, request));

        assertEquals("VERSION_CONFLICT", exception.getCode());
        verify(guard, never()).acquire(any());
        verify(itineraryWrites, never()).saveTripDetails(any(), any(), any());
    }

    @Test
    void rejectsTripUpdateWhenEndDateComesBeforeStartDate() {
        Trip trip = trip(TRIP_ID, "Trip");
        trip.setStartDate(Instant.parse("2026-12-20T00:00:00Z"));
        trip.setEndDate(Instant.parse("2026-12-21T00:00:00Z"));
        trip.setCollaborationVersion(4L);
        UpdateTripRequest request = new UpdateTripRequest();
        request.setExpectedCollaborationVersion(4L);
        request.setStartDate(Instant.parse("2026-12-22T00:00:00Z"));
        request.setEndDate(Instant.parse("2026-12-21T00:00:00Z"));
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.updateTrip(TRIP_ID, USER_ID, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(guard, never()).acquire(any());
        verify(itineraryWrites, never()).saveTripDetails(any(), any(), any());
    }

    @Test
    void deletesTripAndItsRelatedDataAfterOrganizerChecks() {
        Trip trip = trip(TRIP_ID, "Trip to delete");
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));

        service.deleteTrip(TRIP_ID, USER_ID);

        verify(guard).acquire(new ObjectId(TRIP_ID));
        verify(interactionCleanup).deleteForTrip(new ObjectId(TRIP_ID));
        verify(tripDataCleanup).deleteForTrip(new ObjectId(TRIP_ID));
        verify(members).deleteByTripId(new ObjectId(TRIP_ID));
        verify(trips).delete(trip);
    }

    @Test
    void returnsTripWithOrganizerVisibilityForOrganizerMember() {
        Trip trip = trip(TRIP_ID, "Trip details");
        TripResponse expected = new TripResponse();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(membership(new ObjectId(TRIP_ID), TripMember.TripRole.ORGANIZER));
        when(mapper.toResponse(trip, true)).thenReturn(expected);

        TripResponse response = service.getTripById(TRIP_ID, USER_ID);

        assertEquals(expected, response);
        verify(mapper).toResponse(trip, true);
    }

    @Test
    void returnsUnchangedTripWithoutTakingWriteGuard() {
        Trip trip = trip(TRIP_ID, "Same trip");
        Instant start = Instant.parse("2026-12-20T00:00:00Z");
        Instant end = Instant.parse("2026-12-21T00:00:00Z");
        trip.setDestination("Da Nang");
        trip.setStartDate(start);
        trip.setEndDate(end);
        trip.setCollaborationVersion(4L);
        UpdateTripRequest request = new UpdateTripRequest();
        request.setExpectedCollaborationVersion(4L);
        TripResponse expected = new TripResponse();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(mapper.toResponse(trip, true)).thenReturn(expected);

        TripResponse response = service.updateTrip(TRIP_ID, USER_ID, request);

        assertEquals(expected, response);
        verify(guard, never()).acquire(any());
        verify(itineraryWrites, never()).saveTripDetails(any(), any(), any());
    }

    @Test
    void rebasesScheduleAndPublishesDateChangeWhenTripDatesChange() {
        Instant oldStart = Instant.parse("2026-12-20T00:00:00Z");
        Instant oldEnd = Instant.parse("2026-12-21T00:00:00Z");
        Instant newStart = Instant.parse("2026-12-19T00:00:00Z");
        Trip trip = trip(TRIP_ID, "Trip");
        trip.setDestination("Da Nang");
        trip.setStartDate(oldStart);
        trip.setEndDate(oldEnd);
        trip.setCollaborationVersion(4L);
        ItineraryDay retainedDay = new ItineraryDay();
        retainedDay.setId(new ObjectId("64b000000000000000000096"));
        retainedDay.setItems(List.of());
        trip.setItineraryDays(List.of(retainedDay));
        UpdateTripRequest request = new UpdateTripRequest();
        request.setExpectedCollaborationVersion(4L);
        request.setStartDate(newStart);
        ItineraryDay secondDay = new ItineraryDay();
        secondDay.setId(new ObjectId("64b000000000000000000097"));
        ItineraryDay thirdDay = new ItineraryDay();
        thirdDay.setId(new ObjectId("64b000000000000000000098"));
        List<ItineraryDay> rebasedDays = List.of(retainedDay, secondDay, thirdDay);
        TripResponse expected = new TripResponse();
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.rebaseDays(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.eq(newStart),
                org.mockito.ArgumentMatchers.eq(oldEnd))).thenReturn(rebasedDays);
        when(itineraryWrites.saveTripDetails(eq(trip), eq(4L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(trip, true)).thenReturn(expected);

        TripResponse response = service.updateTrip(TRIP_ID, USER_ID, request);

        assertEquals(expected, response);
        assertEquals(newStart, trip.getStartDate());
        assertEquals(rebasedDays, trip.getItineraryDays());
        verify(schedule).rebaseDays(org.mockito.ArgumentMatchers.anyList(), eq(newStart), eq(oldEnd));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void previewsShorterDateRangeAndListsDaysAndItemsThatWouldBeRemoved() {
        Instant oldStart = Instant.parse("2026-12-20T00:00:00Z");
        Instant oldEnd = Instant.parse("2026-12-22T00:00:00Z");
        Instant newStart = Instant.parse("2026-12-20T00:00:00Z");
        Instant newEnd = Instant.parse("2026-12-20T00:00:00Z");
        ObjectId removedDayId = new ObjectId("64b0000000000000000000a4");
        ObjectId removedItemId = new ObjectId("64b0000000000000000000a5");
        Trip trip = trip(TRIP_ID, "Trip");
        trip.setStartDate(oldStart);
        trip.setEndDate(oldEnd);
        trip.setCollaborationVersion(6L);
        ItineraryDay keptDay = day("64b0000000000000000000a6", oldStart, List.of());
        com.vigo_be.modules.trip.model.embedded.ItineraryItem removedItem =
                new com.vigo_be.modules.trip.model.embedded.ItineraryItem();
        removedItem.setId(removedItemId);
        ItineraryDay removedDay = day(removedDayId.toHexString(), oldEnd, List.of(removedItem));
        trip.setItineraryDays(List.of(keptDay, removedDay));
        ItineraryDay newKeptDay = day("64b0000000000000000000a7", newStart, List.of());
        TripDateRangePreviewRequest request = new TripDateRangePreviewRequest(newStart, newEnd);
        when(trips.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.createDays(newStart, newEnd)).thenReturn(List.of(newKeptDay));
        when(interactionCleanup.previewForItems(new ObjectId(TRIP_ID), List.of(removedItemId)))
                .thenReturn(new InteractionCleanupPreview(2L, 3L));
        when(previewTokens.generateDateRangeToken(eq(USER_ID), eq(TRIP_ID), eq(newStart), eq(newEnd), eq(6L),
                any(), any(), eq(2L), eq(3L), any(Instant.class))).thenReturn("signed-preview");

        var response = service.previewDateRange(TRIP_ID, USER_ID, request);

        assertEquals(List.of(removedDayId.toHexString()), response.removedDayIds());
        assertEquals(List.of(removedItemId.toHexString()), response.removedItemIds());
        assertEquals(2L, response.voteCount());
        assertEquals(3L, response.commentCount());
        assertEquals(true, response.requiresDeletionConfirmation());
        assertEquals("signed-preview", response.previewToken());
        verify(interactionCleanup).previewForItems(new ObjectId(TRIP_ID), List.of(removedItemId));
    }

    @Test
    void rejectsDateRangePreviewWhenEndDatePrecedesStartDate() {
        TripDateRangePreviewRequest request = new TripDateRangePreviewRequest(
                Instant.parse("2026-12-22T00:00:00Z"), Instant.parse("2026-12-21T00:00:00Z"));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.previewDateRange(TRIP_ID, USER_ID, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, schedule, interactionCleanup, previewTokens);
    }

    private ItineraryDay day(String id, Instant date, List<com.vigo_be.modules.trip.model.embedded.ItineraryItem> items) {
        ItineraryDay day = new ItineraryDay();
        day.setId(new ObjectId(id));
        day.setDate(date);
        day.setItems(items);
        return day;
    }

    private Trip trip(String id, String name) {
        Trip trip = new Trip();
        trip.setId(new ObjectId(id));
        trip.setName(name);
        return trip;
    }

    private TripMember membership(ObjectId tripId, TripMember.TripRole role) {
        TripMember membership = new TripMember();
        membership.setTripId(tripId);
        membership.setUserId(new ObjectId(USER_ID));
        membership.setRole(role);
        return membership;
    }
}

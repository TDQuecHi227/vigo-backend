package com.vigo_be.modules.itinerary.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
import com.vigo_be.modules.itinerary.dto.request.CreateItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.MoveItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.ReorderItineraryItemsRequest;
import com.vigo_be.modules.itinerary.dto.request.UpdateItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.response.ItineraryResponse;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import com.vigo_be.modules.itinerary.dto.response.ItemDeletionPreviewResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripMapper;
import com.vigo_be.modules.trip.service.TripMemberService;
import com.vigo_be.modules.trip.service.TripService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.vigo_be.modules.trip.model.TripMember;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItineraryServiceTest {

    private static final String TRIP_ID = "64b0000000000000000000a1";
    private static final String DAY_ID = "64b0000000000000000000a2";
    private static final String ACTOR_ID = "64b0000000000000000000a3";

    @Mock private TripService trips;
    @Mock private TripRepository tripRepository;
    @Mock private TripMemberRepository members;
    @Mock private TripMemberService memberService;
    @Mock private TripMapper mapper;
    @Mock private ItinerarySchedule schedule;
    @Mock private TripItineraryWriteRepository itineraryWrites;
    @Mock private TripCollaborationGuard guard;
    @Mock private TripEventPublisher events;
    @Mock private InteractionCleanup cleanup;
    @Mock private ItineraryPreviewTokenService previewTokens;
    @Mock private PlaceLookup places;
    @Mock private com.vigo_be.modules.trip.service.TripDataCleanup tripDataCleanup;
    @InjectMocks private ItineraryService service;

    @Test
    void rejectsInvalidTripIdBeforeMembershipOrDatabaseAccess() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createItem("bad-trip", "64b0000000000000000000a1",
                        "64b0000000000000000000a2", null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, tripRepository, members, memberService, mapper,
                schedule, itineraryWrites, guard, events, cleanup, previewTokens, places);
    }

    @Test
    void rejectsInvalidDayIdBeforeCheckingMembership() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createItem("64b0000000000000000000a1", "bad-day",
                        "64b0000000000000000000a2", null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, tripRepository, members, memberService, mapper,
                schedule, itineraryWrites, guard, events, cleanup, previewTokens, places);
    }

    @Test
    void viewerCannotCreateItineraryItemAndDoesNotAcquireWriteGuard() {
        TripMember viewer = new TripMember();
        viewer.setRole(TripMember.TripRole.VIEWER);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID))).thenReturn(viewer);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createItem(TRIP_ID, DAY_ID, ACTOR_ID, null));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(memberService).requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID));
        verifyNoInteractions(tripRepository, schedule, itineraryWrites, guard, events, cleanup, places);
    }

    @Test
    void createsItemForWritableMemberAndPersistsSortedSchedule() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        Trip trip = trip(day(DAY_ID, new ArrayList<>()));
        CreateItineraryItemRequest request = new CreateItineraryItemRequest(
                "  Visit museum  ", "10:00", "11:00", "bring tickets", false);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID))).thenReturn(member);
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.resolveTimeRange(any(), any(), eq("10:00"), eq("11:00")))
                .thenReturn(new ItinerarySchedule.TimeRange(
                        LocalDateTime.parse("2026-12-26T10:00:00"), LocalDateTime.parse("2026-12-26T11:00:00")));
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(any(ItineraryItem.class))).thenReturn(new ItineraryItemResponse());

        ItineraryItemResponse response = service.createItem(TRIP_ID, DAY_ID, ACTOR_ID, request);

        assertEquals(1, trip.getItineraryDays().get(0).getItems().size());
        ItineraryItem saved = trip.getItineraryDays().get(0).getItems().get(0);
        assertEquals("Visit museum", saved.getTitle());
        assertEquals("10:00", saved.getStartTime());
        assertEquals(1, saved.getOrder());
        assertEquals(1L, saved.getVersion());
        assertNotNull(response);
        verify(guard).acquire(new ObjectId(TRIP_ID));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void rejectsUpdateWhenItemVersionIsStaleBeforeSaving() {
        ItineraryItem item = item("64b0000000000000000000a4", "Current activity", 2L);
        Trip trip = trip(day(DAY_ID, new ArrayList<>(List.of(item))));
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.MEMBER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));

        ItineraryConflictException exception = assertThrows(ItineraryConflictException.class,
                () -> service.updateItem(TRIP_ID, item.getId().toHexString(), ACTOR_ID,
                        new UpdateItineraryItemRequest(1L, "Changed", null, null, null)));

        assertEquals("VERSION_CONFLICT", exception.getCode());
        verify(itineraryWrites, never()).saveSchedule(any(), any(), any());
        verify(events, never()).publishAfterCommit(any());
    }

    @Test
    void removesSelectedPlaceAndIncrementsItemVersion() {
        ItineraryItem item = item("64b0000000000000000000a4", "Lunch", 4L);
        item.setPlaceId(new ObjectId("64b0000000000000000000a5"));
        ItineraryDay day = day(DAY_ID, new ArrayList<>(List.of(item)));
        Trip trip = trip(day);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.ORGANIZER));
        when(members.findByTripIdAndUserId(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(Optional.of(member(TripMember.TripRole.ORGANIZER)));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(item)).thenReturn(new ItineraryItemResponse());

        service.removePlace(TRIP_ID, item.getId().toHexString(), 4L, ACTOR_ID);

        org.junit.jupiter.api.Assertions.assertNull(item.getPlaceId());
        assertEquals(5L, item.getVersion());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void previewsDeletionWithInteractionCountsAndSignedToken() {
        ItineraryItem item = item("64b0000000000000000000a4", "Old town", 2L);
        Trip trip = trip(day(DAY_ID, new ArrayList<>(List.of(item))));
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.ORGANIZER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(cleanup.previewForItems(new ObjectId(TRIP_ID), List.of(item.getId())))
                .thenReturn(new InteractionCleanupPreview(3, 4));
        when(previewTokens.generateItemDeletionToken(eq(ACTOR_ID), eq(TRIP_ID),
                eq(item.getId().toHexString()), eq(2L), eq(3L), eq(3L), eq(4L), any(Instant.class)))
                .thenReturn("signed-preview-token");

        ItemDeletionPreviewResponse response = service.previewItemDeletion(
                TRIP_ID, item.getId().toHexString(), ACTOR_ID);

        assertEquals(3L, response.voteCount());
        assertEquals(4L, response.commentCount());
        assertEquals("signed-preview-token", response.previewToken());
    }

    @Test
    void reordersItemsAndPublishesScheduleUpdate() {
        ItineraryItem first = item("64b0000000000000000000a4", "First", 1L);
        ItineraryItem second = item("64b0000000000000000000a5", "Second", 1L);
        second.setOrder(2);
        ItineraryDay day = day(DAY_ID, new ArrayList<>(List.of(first, second)));
        Trip trip = trip(day);
        ReorderItineraryItemsRequest request = new ReorderItineraryItemsRequest();
        request.setItemIds(List.of(second.getId().toHexString(), first.getId().toHexString()));
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.MEMBER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.recalculateTimesAfterReorder(any(), any(), any(), any(), any(), any()))
                .thenReturn(Set.of());
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(any(ItineraryItem.class))).thenAnswer(invocation -> new ItineraryItemResponse());

        List<ItineraryItemResponse> response = service.reorderItems(TRIP_ID, DAY_ID, ACTOR_ID, request);

        assertEquals(2, response.size());
        assertEquals(second.getId(), day.getItems().get(0).getId());
        assertEquals(1, day.getItems().get(0).getOrder());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void returnsItineraryDaysWithLocalDayNumbersAndTimezone() {
        TripResponse tripResponse = new TripResponse();
        tripResponse.setId(TRIP_ID);
        tripResponse.setCollaborationVersion(9L);
        ItineraryDayResponse first = new ItineraryDayResponse();
        first.setId(DAY_ID);
        first.setDate(Instant.parse("2026-12-26T17:00:00Z"));
        first.setItems(List.of(new ItineraryItemResponse()));
        ItineraryDayResponse second = new ItineraryDayResponse();
        second.setId("64b0000000000000000000a6");
        second.setDate(Instant.parse("2026-12-27T17:00:00Z"));
        second.setItems(List.of());
        tripResponse.setItineraryDays(List.of(first, second));
        when(trips.getTripById(TRIP_ID, ACTOR_ID)).thenReturn(tripResponse);

        ItineraryResponse response = service.getItinerary(TRIP_ID, ACTOR_ID);

        assertEquals("Asia/Ho_Chi_Minh", response.timeZone());
        assertEquals(9L, response.collaborationVersion());
        assertEquals(1, response.days().get(0).dayNumber());
        assertEquals(java.time.LocalDate.of(2026, 12, 27), response.days().get(0).date());
        assertEquals(2, response.days().get(1).dayNumber());
        assertEquals(1, response.days().get(0).items().size());
    }

    @Test
    void updatesItemDetailsAndIncrementsVersionAfterSuccessfulCompareAndSet() {
        ItineraryItem item = item("64b0000000000000000000a4", "Old title", 1L);
        Trip trip = trip(day(DAY_ID, new ArrayList<>(List.of(item))));
        UpdateItineraryItemRequest request = new UpdateItineraryItemRequest(
                1L, "  New title  ", "09:00", "10:00", "updated note", false);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.MEMBER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.resolveTimeRange(any(), any(), eq("09:00"), eq("10:00")))
                .thenReturn(new ItinerarySchedule.TimeRange(
                        LocalDateTime.parse("2026-12-26T09:00:00"), LocalDateTime.parse("2026-12-26T10:00:00")));
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(item)).thenReturn(new ItineraryItemResponse());

        service.updateItem(TRIP_ID, item.getId().toHexString(), ACTOR_ID, request);

        assertEquals("New title", item.getTitle());
        assertEquals("updated note", item.getNote());
        assertEquals(2L, item.getVersion());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void movesItemToAnotherDayAndPersistsBothAffectedDays() {
        ItineraryItem item = item("64b0000000000000000000a4", "Visit museum", 1L);
        ItineraryDay sourceDay = day(DAY_ID, new ArrayList<>(List.of(item)));
        ItineraryDay targetDay = day("64b0000000000000000000a6", new ArrayList<>());
        targetDay.setDate(Instant.parse("2026-12-27T00:00:00Z"));
        Trip trip = trip(List.of(sourceDay, targetDay));
        MoveItineraryItemRequest request = new MoveItineraryItemRequest(
                targetDay.getId().toHexString(), 1, 1L);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.MEMBER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(schedule.resolveTimeRange(any(), any(), eq("08:00"), eq("09:00")))
                .thenReturn(new ItinerarySchedule.TimeRange(
                        LocalDateTime.parse("2026-12-27T08:00:00"), LocalDateTime.parse("2026-12-27T09:00:00")));
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(item)).thenReturn(new ItineraryItemResponse());

        service.moveItem(TRIP_ID, item.getId().toHexString(), ACTOR_ID, request);

        assertTrue(sourceDay.getItems().isEmpty());
        assertEquals(item, targetDay.getItems().get(0));
        assertEquals(2L, item.getVersion());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void deletesItemOnlyWhenPreviewClaimsStillMatchCurrentState() {
        ItineraryItem item = item("64b0000000000000000000a4", "Museum", 2L);
        Trip trip = trip(day(DAY_ID, new ArrayList<>(List.of(item))));
        var claims = new ItineraryPreviewTokenService.ItemDeletionClaims(
                "ITEM_DELETION", ACTOR_ID, TRIP_ID, item.getId().toHexString(), 2L, 2L,
                1L, 2L, Instant.now().plusSeconds(300));
        when(previewTokens.parseAndVerifyItemDeletionToken("preview-token")).thenReturn(claims);
        when(memberService.requireMember(new ObjectId(TRIP_ID), new ObjectId(ACTOR_ID)))
                .thenReturn(member(TripMember.TripRole.ORGANIZER));
        when(tripRepository.findById(new ObjectId(TRIP_ID))).thenReturn(Optional.of(trip));
        when(cleanup.previewForItems(new ObjectId(TRIP_ID), List.of(item.getId())))
                .thenReturn(new InteractionCleanupPreview(1L, 2L));
        when(itineraryWrites.saveSchedule(eq(trip), eq(3L), any(Instant.class))).thenReturn(true);

        service.deleteItem(TRIP_ID, item.getId().toHexString(), "preview-token", ACTOR_ID);

        assertTrue(trip.getItineraryDays().get(0).getItems().isEmpty());
        verify(cleanup).deleteForItems(new ObjectId(TRIP_ID), List.of(item.getId()));
        verify(tripDataCleanup).deleteForItems(new ObjectId(TRIP_ID), List.of(item.getId()));
        verify(events).publishAfterCommit(any());
    }

    private Trip trip(ItineraryDay day) {
        return trip(List.of(day));
    }

    private Trip trip(List<ItineraryDay> days) {
        Trip trip = new Trip();
        trip.setId(new ObjectId(TRIP_ID));
        trip.setStartDate(Instant.parse("2026-12-26T00:00:00Z"));
        trip.setEndDate(Instant.parse("2026-12-27T00:00:00Z"));
        trip.setCollaborationVersion(3L);
        trip.setItineraryDays(new ArrayList<>(days));
        return trip;
    }

    private ItineraryDay day(String id, List<ItineraryItem> items) {
        ItineraryDay day = new ItineraryDay();
        day.setId(new ObjectId(id));
        day.setDate(Instant.parse("2026-12-26T00:00:00Z"));
        day.setItems(items);
        return day;
    }

    private ItineraryItem item(String id, String title, long version) {
        ItineraryItem item = new ItineraryItem();
        item.setId(new ObjectId(id));
        item.setTitle(title);
        item.setStartTime("08:00");
        item.setEndTime("09:00");
        item.setOrder(1);
        item.setVersion(version);
        item.setFlexible(false);
        return item;
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setTripId(new ObjectId(TRIP_ID));
        member.setUserId(new ObjectId(ACTOR_ID));
        member.setRole(role);
        return member;
    }
}

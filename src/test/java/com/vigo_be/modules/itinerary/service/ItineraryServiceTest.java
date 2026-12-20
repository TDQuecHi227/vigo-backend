package com.vigo_be.modules.itinerary.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ItineraryServiceTest {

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
        String tripId = "64b0000000000000000000a1";
        String dayId = "64b0000000000000000000a2";
        String actorId = "64b0000000000000000000a3";
        TripMember viewer = new TripMember();
        viewer.setRole(TripMember.TripRole.VIEWER);
        when(memberService.requireMember(new org.bson.types.ObjectId(tripId),
                new org.bson.types.ObjectId(actorId))).thenReturn(viewer);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createItem(tripId, dayId, actorId, null));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(memberService).requireMember(new org.bson.types.ObjectId(tripId),
                new org.bson.types.ObjectId(actorId));
        verifyNoInteractions(tripRepository, schedule, itineraryWrites, guard, events, cleanup, places);
    }
}

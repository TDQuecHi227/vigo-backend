package com.vigo_be.modules.trip.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.itinerary.service.ItineraryPreviewTokenService;
import com.vigo_be.modules.itinerary.service.ItinerarySchedule;
import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @Mock private TripMemberService memberService;
    @Mock private TripMapper mapper;
    @Mock private ItinerarySchedule schedule;
    @Mock private TripItineraryWriteRepository itineraryWrites;
    @Mock private TripCollaborationGuard guard;
    @Mock private InteractionCleanup interactionCleanup;
    @Mock private TripEventPublisher events;
    @Mock private ItineraryPreviewTokenService previewTokens;
    @InjectMocks private TripService service;

    @Test
    void rejectsInvalidUserIdBeforeListingTrips() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getTrips("bad-user", PageRequest.of(0, 10)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(trips, members, memberService, mapper, schedule, itineraryWrites,
                guard, interactionCleanup, events, previewTokens);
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
        String userId = "64b000000000000000000092";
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

        service.createTrip(userId, request);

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
        assertEquals(new org.bson.types.ObjectId(userId), memberCaptor.getValue().getUserId());
        verify(schedule, times(1)).createDays(start, end);
    }
}

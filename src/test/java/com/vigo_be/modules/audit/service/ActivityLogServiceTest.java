package com.vigo_be.modules.audit.service;

import com.vigo_be.modules.audit.model.ActivityLog;
import com.vigo_be.modules.audit.repository.ActivityLogRepository;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivityLogServiceTest {
    private static final ObjectId TRIP_ID = new ObjectId("64b000000000000000000001");
    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000002");

    @Mock
    private ActivityLogRepository activityLogs;

    @Mock
    private TripMemberRepository members;

    @InjectMocks
    private ActivityLogService activityLogService;

    @Test
    void listForTripReturnsLogsForTripMember() {
        TripMember membership = new TripMember();
        membership.setTripId(TRIP_ID);
        membership.setUserId(USER_ID);
        ActivityLog log = new ActivityLog();
        log.setId(new ObjectId("64b000000000000000000003"));
        log.setTripId(TRIP_ID);
        log.setActorId(USER_ID);
        log.setAction("ITEM_CREATED");
        log.setEntityType("ITINERARY_UPDATED");
        log.setDescription("Member updated itinerary.");
        log.setCreatedAt(Instant.now());

        when(members.findByTripIdAndUserId(TRIP_ID, USER_ID)).thenReturn(Optional.of(membership));
        when(activityLogs.findByTripIdOrderByCreatedAtDescIdDesc(any(ObjectId.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(log)));

        var result = activityLogService.listForTrip(TRIP_ID.toHexString(), USER_ID.toHexString(), 0, 20);

        assertEquals(1, result.getTotalElements());
        assertEquals(log.getId().toHexString(), result.getContent().getFirst().id());
        verify(activityLogs).findByTripIdOrderByCreatedAtDescIdDesc(any(ObjectId.class), any(PageRequest.class));
    }

    @Test
    void listForTripRejectsNonMember() {
        when(members.findByTripIdAndUserId(TRIP_ID, USER_ID)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> activityLogService.listForTrip(TRIP_ID.toHexString(), USER_ID.toHexString(), 0, 20));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(activityLogs, org.mockito.Mockito.never())
                .findByTripIdOrderByCreatedAtDescIdDesc(any(ObjectId.class), any(PageRequest.class));
    }
}

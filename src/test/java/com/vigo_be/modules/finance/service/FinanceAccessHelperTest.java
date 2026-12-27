package com.vigo_be.modules.finance.service;

import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceAccessHelperTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b0000000000000000000f1");
    private static final ObjectId USER_ID = new ObjectId("64b0000000000000000000f2");

    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @Mock private UserRepository users;
    @Mock private TripCollaborationGuard guard;
    @Mock private TripEventPublisher events;

    @Test
    void rejectsMalformedObjectIdWithBadRequest() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service().parseObjectId("bad-id", "tripId"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void deniesViewerWriteAccessToTripFinance() {
        TripMember viewer = new TripMember();
        viewer.setRole(TripMember.TripRole.VIEWER);
        when(members.findByTripIdAndUserId(TRIP_ID, USER_ID)).thenReturn(Optional.of(viewer));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service().requireWriteMember(TRIP_ID, USER_ID));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void returnsReadableNameForMemberAndFallbackWhenUserHasLeft() {
        FinanceAccessHelper helper = service();

        assertEquals("Thành viên đã rời", helper.displayName(java.util.Map.of(), USER_ID));
        assertNull(helper.displayName(java.util.Map.of(), null));
    }

    @Test
    void acquiresWriteGuardBeforePublishingFinanceEvent() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setCollaborationVersion(6L);
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));

        service().publishFinanceEvent(TRIP_ID, USER_ID, USER_ID,
                com.vigo_be.infrastructure.sse.TripEvent.Action.EXPENSE_CREATED);

        verify(guard).acquire(TRIP_ID);
        verify(events).publishAfterCommit(org.mockito.ArgumentMatchers.argThat(event ->
                event.getVersion() == 6L && event.getTripId().equals(TRIP_ID.toHexString())));
    }

    private FinanceAccessHelper service() {
        return new FinanceAccessHelper(trips, members, users, guard, events);
    }
}

package com.vigo_be.modules.interaction.service;

import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.ItineraryAccess;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoteAccessServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b000000000000000000021");
    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000022");

    @Mock private TripMemberRepository members;
    @Mock private ItineraryAccess itinerary;
    @Mock private TripCollaborationGuard guard;
    @Mock private PlaceLookup places;
    private VoteAccessService service;

    @BeforeEach
    void setUp() {
        service = new VoteAccessService(members, Optional.empty(), Optional.empty(), Optional.empty());
    }

    @Test
    void viewerCanReadButCannotWrite() {
        TripMember viewer = member(TripMember.TripRole.VIEWER);
        when(members.findByTripIdAndUserId(TRIP_ID, USER_ID)).thenReturn(Optional.of(viewer));

        assertEquals(viewer, service.requireMember(TRIP_ID, USER_ID));
        assertThrows(InteractionException.class, () -> service.requireWritableMember(TRIP_ID, USER_ID));
    }

    @Test
    void rejectsMembershipWithMismatchedIdentityAsInvalidStoredData() {
        TripMember invalid = member(TripMember.TripRole.MEMBER);
        invalid.setUserId(new ObjectId("64b000000000000000000099"));
        when(members.findByTripIdAndUserId(TRIP_ID, USER_ID)).thenReturn(Optional.of(invalid));

        assertThrows(InteractionException.class, () -> service.requireMember(TRIP_ID, USER_ID));
    }

    @Test
    void missingItineraryIntegrationFailsClosed() {
        assertThrows(InteractionException.class, () -> service.requireReadableItem(
                TRIP_ID, new ObjectId("64b000000000000000000023"), USER_ID));
        verifyNoInteractions(itinerary, guard, places);
    }

    @Test
    void configuredGuardIsAcquiredOnlyAfterItineraryIntegrationExists() {
        VoteAccessService configured = new VoteAccessService(members, Optional.of(itinerary),
                Optional.of(guard), Optional.of(places));

        configured.acquireGuard(TRIP_ID);

        verify(guard).acquire(TRIP_ID);
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId());
        member.setTripId(TRIP_ID);
        member.setUserId(USER_ID);
        member.setRole(role);
        return member;
    }
}

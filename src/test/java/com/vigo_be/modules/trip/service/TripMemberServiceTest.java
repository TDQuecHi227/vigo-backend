package com.vigo_be.modules.trip.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.finance.service.FinanceLedgerService;
import com.vigo_be.modules.interaction.service.contract.InteractionMembershipHandler;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class TripMemberServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b000000000000000000001");
    private static final ObjectId ORGANIZER_ID = new ObjectId("64b000000000000000000002");
    private static final ObjectId MEMBER_ID = new ObjectId("64b000000000000000000003");

    @Mock
    private TripMemberRepository tripMemberRepository;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TripMapper tripMapper;
    @Mock
    private TripCollaborationGuard collaborationGuard;
    @Mock
    private FinanceLedgerService financeLedger;
    @Mock
    private InteractionMembershipHandler interactionMembership;
    @Mock
    private TripEventPublisher events;
    @InjectMocks
    private TripMemberService tripMemberService;

    @Test
    void organizerCannotLeaveTrip() {
        TripMember organizer = membership(ORGANIZER_ID, TripRole.ORGANIZER);
        when(tripRepository.existsById(TRIP_ID)).thenReturn(true);
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, ORGANIZER_ID))
                .thenReturn(Optional.of(organizer));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> tripMemberService.leaveTrip(TRIP_ID.toHexString(), ORGANIZER_ID.toHexString()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(tripMemberRepository, never()).delete(organizer);
        verify(interactionMembership, never()).memberLeft(TRIP_ID, organizer.getId(), ORGANIZER_ID);
    }

    @Test
    void memberCannotChangeAnotherMembersRole() {
        TripMember member = membership(ORGANIZER_ID, TripRole.MEMBER);
        when(tripRepository.existsById(TRIP_ID)).thenReturn(true);
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, ORGANIZER_ID))
                .thenReturn(Optional.of(member));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> tripMemberService.updateMemberRole(
                        TRIP_ID.toHexString(), ORGANIZER_ID.toHexString(), MEMBER_ID.toHexString(), TripRole.VIEWER));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(collaborationGuard, never()).acquire(TRIP_ID);
        verify(tripMemberRepository, never()).save(member);
    }

    @Test
    void memberCanLeaveTripAndMembershipHooksRun() {
        TripMember member = membership(MEMBER_ID, TripRole.MEMBER);
        when(tripRepository.existsById(TRIP_ID)).thenReturn(true);
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, MEMBER_ID))
                .thenReturn(Optional.of(member));

        tripMemberService.leaveTrip(TRIP_ID.toHexString(), MEMBER_ID.toHexString());

        verify(tripMemberRepository).delete(member);
        verify(interactionMembership).memberLeft(TRIP_ID, member.getId(), MEMBER_ID);
        verify(financeLedger).requireMemberCanLeave(TRIP_ID, MEMBER_ID);
    }

    @Test
    void organizerCanPromoteMemberToViewerAndRunsInteractionHook() {
        TripMember organizer = membership(ORGANIZER_ID, TripRole.ORGANIZER);
        TripMember member = membership(MEMBER_ID, TripRole.MEMBER);
        when(tripRepository.existsById(TRIP_ID)).thenReturn(true);
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, ORGANIZER_ID))
                .thenReturn(Optional.of(organizer));
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, MEMBER_ID)).thenReturn(Optional.of(member));
        when(tripMemberRepository.save(member)).thenReturn(member);
        when(tripMapper.toResponse(member)).thenReturn(new com.vigo_be.modules.trip.dto.response.TripMemberResponse());

        tripMemberService.updateMemberRole(TRIP_ID.toHexString(), ORGANIZER_ID.toHexString(),
                MEMBER_ID.toHexString(), TripRole.VIEWER);

        assertEquals(TripRole.VIEWER, member.getRole());
        verify(collaborationGuard).acquire(TRIP_ID);
        verify(interactionMembership).memberBecameViewer(TRIP_ID, member.getId(), MEMBER_ID);
        verify(events, never()).publishAfterCommit(any());
    }

    @Test
    void organizerCanRemoveMemberAfterFinanceCheck() {
        TripMember organizer = membership(ORGANIZER_ID, TripRole.ORGANIZER);
        TripMember member = membership(MEMBER_ID, TripRole.MEMBER);
        when(tripRepository.existsById(TRIP_ID)).thenReturn(true);
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, ORGANIZER_ID))
                .thenReturn(Optional.of(organizer));
        when(tripMemberRepository.findByTripIdAndUserId(TRIP_ID, MEMBER_ID)).thenReturn(Optional.of(member));

        tripMemberService.removeMember(TRIP_ID.toHexString(), ORGANIZER_ID.toHexString(), MEMBER_ID.toHexString());

        verify(financeLedger).requireMemberCanLeave(TRIP_ID, MEMBER_ID);
        verify(tripMemberRepository).delete(member);
        verify(interactionMembership).memberRemoved(TRIP_ID, member.getId(), MEMBER_ID);
    }

    private TripMember membership(ObjectId userId, TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId());
        member.setTripId(TRIP_ID);
        member.setUserId(userId);
        member.setRole(role);
        return member;
    }
}

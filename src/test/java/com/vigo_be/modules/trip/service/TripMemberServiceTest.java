package com.vigo_be.modules.trip.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class TripMemberServiceTest {

    private final TripMemberRepository members = mock(TripMemberRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final TripMemberService service = new TripMemberService(members, trips, new TripMapper());
    private final ObjectId tripId = new ObjectId();
    private final ObjectId actorId = new ObjectId();
    private final ObjectId targetId = new ObjectId();

    @BeforeEach
    void setUp() {
        when(trips.existsById(tripId)).thenReturn(true);
    }

    @Test
    void membersCanListTripMembers() {
        TripMember actor = givenMember(actorId, TripRole.MEMBER);
        when(members.findByTripId(tripId)).thenReturn(List.of(actor));
        var response = service.getTripMembers(tripId.toHexString(), actorId.toHexString());
        assertEquals(actorId.toHexString(), response.getFirst().getUserId());
        assertEquals(TripRole.MEMBER, response.getFirst().getRole());
    }

    @Test
    void outsidersCannotListMembers() {
        assertStatus(HttpStatus.FORBIDDEN,
                () -> service.getTripMembers(tripId.toHexString(), actorId.toHexString()));
        verify(members, never()).findByTripId(any());
    }

    @Test
    void organizerCanChangeMemberToViewer() {
        givenMember(actorId, TripRole.ORGANIZER);
        TripMember target = givenMember(targetId, TripRole.MEMBER);
        when(members.save(target)).thenReturn(target);
        var response = service.updateMemberRole(tripId.toHexString(), actorId.toHexString(),
                targetId.toHexString(), TripRole.VIEWER);
        assertEquals(TripRole.VIEWER, response.getRole());
        verify(members).save(target);
    }

    @Test
    void memberCannotChangeRolesOrRemoveOtherMembers() {
        givenMember(actorId, TripRole.MEMBER);
        assertStatus(HttpStatus.FORBIDDEN,
                () -> service.updateMemberRole(tripId.toHexString(), actorId.toHexString(),
                        targetId.toHexString(), TripRole.VIEWER));
        assertStatus(HttpStatus.FORBIDDEN,
                () -> service.removeMember(tripId.toHexString(), actorId.toHexString(), targetId.toHexString()));
        verify(members, never()).save(any(TripMember.class));
        verify(members, never()).delete(any(TripMember.class));
    }

    @Test
    void organizerRoleCannotBeGrantedThroughRoleUpdate() {
        givenMember(actorId, TripRole.ORGANIZER);
        assertStatus(HttpStatus.BAD_REQUEST,
                () -> service.updateMemberRole(tripId.toHexString(), actorId.toHexString(),
                        targetId.toHexString(), TripRole.ORGANIZER));
        verify(members, never()).save(any(TripMember.class));
    }

    @Test
    void organizerCannotBeDemotedRemovedOrLeave() {
        givenMember(actorId, TripRole.ORGANIZER);
        assertStatus(HttpStatus.CONFLICT,
                () -> service.updateMemberRole(tripId.toHexString(), actorId.toHexString(),
                        actorId.toHexString(), TripRole.MEMBER));
        assertStatus(HttpStatus.CONFLICT,
                () -> service.removeMember(tripId.toHexString(), actorId.toHexString(), actorId.toHexString()));
        assertStatus(HttpStatus.CONFLICT,
                () -> service.leaveTrip(tripId.toHexString(), actorId.toHexString()));
        verify(members, never()).save(any(TripMember.class));
        verify(members, never()).delete(any(TripMember.class));
    }

    @Test
    void viewerCanLeaveTrip() {
        TripMember actor = givenMember(actorId, TripRole.VIEWER);
        service.leaveTrip(tripId.toHexString(), actorId.toHexString());
        verify(members).delete(actor);
    }

    @Test
    void organizerCanRemoveMember() {
        givenMember(actorId, TripRole.ORGANIZER);
        TripMember target = givenMember(targetId, TripRole.MEMBER);
        service.removeMember(tripId.toHexString(), actorId.toHexString(), targetId.toHexString());
        verify(members).delete(target);
    }

    @Test
    void missingTargetReturnsNotFound() {
        givenMember(actorId, TripRole.ORGANIZER);
        assertStatus(HttpStatus.NOT_FOUND,
                () -> service.removeMember(tripId.toHexString(), actorId.toHexString(), targetId.toHexString()));
    }

    @Test
    void missingTripReturnsNotFoundBeforeMemberChanges() {
        when(trips.existsById(tripId)).thenReturn(false);
        assertStatus(HttpStatus.NOT_FOUND,
                () -> service.leaveTrip(tripId.toHexString(), actorId.toHexString()));
        verifyNoInteractions(members);
    }

    private TripMember givenMember(ObjectId userId, TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId());
        member.setTripId(tripId);
        member.setUserId(userId);
        member.setRole(role);
        when(members.findByTripIdAndUserId(tripId, userId)).thenReturn(Optional.of(member));
        return member;
    }

    private void assertStatus(HttpStatus status, Runnable action) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(status, exception.getStatusCode());
    }
}

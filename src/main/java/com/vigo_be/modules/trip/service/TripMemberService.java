package com.vigo_be.modules.trip.service;

import com.vigo_be.modules.finance.service.FinanceLedgerService;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.interaction.service.contract.InteractionMembershipHandler;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.trip.model.Trip;
import java.util.UUID;
import java.time.Instant;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.vigo_be.modules.trip.dto.response.TripMemberResponse;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class TripMemberService {

    private final TripMemberRepository tripMemberRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final TripMapper tripMapper;
    private final TripCollaborationGuard collaborationGuard;
    private final InteractionMembershipHandler interactionMembership;
    private final TripEventPublisher events;
    private final FinanceLedgerService financeLedger;

    public List<TripMemberResponse> getTripMembers(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        requireTripExists(id);
        requireMember(id, userId);
        List<TripMember> list = tripMemberRepository.findByTripId(id);
        List<ObjectId> userIds = list.stream().map(TripMember::getUserId).toList();
        Map<ObjectId, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        return list.stream().map(member -> {
            TripMemberResponse res = tripMapper.toResponse(member);
            User u = users.get(member.getUserId());
            if (u != null) {
                res.setDisplayName(u.getDisplayName());
                res.setEmail(u.getEmail());
            }
            return res;
        }).toList();
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripMemberResponse updateMemberRole(String tripId, String currentUserId,
                                                String memberUserId, TripRole role) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId actorId = TripIds.parse(currentUserId, "User ID");
        ObjectId targetId = TripIds.parse(memberUserId, "Member user ID");
        requireTripExists(id);
        requireOrganizer(id, actorId);
        if (role == null || role == TripRole.ORGANIZER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Role must be MEMBER or VIEWER");
        }
        collaborationGuard.acquire(id);
        requireOrganizer(id, actorId);
        TripMember member = findMember(id, targetId);
        requireNotOrganizer(member);
        if (member.getRole() == role) {
            return tripMapper.toResponse(member);
        }
        member.setRole(role);
        TripMember saved = tripMemberRepository.save(member);
        if (role == TripRole.VIEWER) {
            interactionMembership.memberBecameViewer(id, saved.getId(), saved.getUserId());
        } else {
            publishRoleChanged(saved, actorId);
        }
        return tripMapper.toResponse(saved);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void removeMember(String tripId, String currentUserId, String memberUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId actorId = TripIds.parse(currentUserId, "User ID");
        ObjectId targetId = TripIds.parse(memberUserId, "Member user ID");
        requireTripExists(id);
        requireOrganizer(id, actorId);
        collaborationGuard.acquire(id);
        requireOrganizer(id, actorId);
        TripMember member = findMember(id, targetId);
        requireNotOrganizer(member);
        financeLedger.requireMemberCanLeave(id, targetId);
        tripMemberRepository.delete(member);
        interactionMembership.memberRemoved(id, member.getId(), member.getUserId());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void leaveTrip(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        requireTripExists(id);
        requireMember(id, userId);
        collaborationGuard.acquire(id);
        TripMember member = requireMember(id, userId);
        requireNotOrganizer(member);
        financeLedger.requireMemberCanLeave(id, userId);
        tripMemberRepository.delete(member);
        interactionMembership.memberLeft(id, member.getId(), member.getUserId());
    }

    private void publishRoleChanged(TripMember member, ObjectId actorId) {
        Trip trip = tripRepository.findById(member.getTripId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        events.publishAfterCommit(new TripEvent(
                UUID.randomUUID().toString(), TripEvent.EventType.MEMBERSHIP_UPDATED,
                member.getTripId().toHexString(), member.getId().toHexString(), null,
                TripEvent.Action.ROLE_CHANGED, trip.getCollaborationVersion(),
                Instant.now(), List.of(), List.of(), List.of(), null, actorId.toHexString()));
    }

    public TripMember requireMember(ObjectId tripId, ObjectId userId) {
        return tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "You are not a member of this trip"));
    }

    public TripMember requireOrganizer(ObjectId tripId, ObjectId userId) {
        TripMember member = requireMember(tripId, userId);
        if (member.getRole() != TripRole.ORGANIZER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Organizer permission is required");
        }
        return member;
    }

    private TripMember findMember(ObjectId tripId, ObjectId userId) {
        return tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip member not found"));
    }

    private void requireNotOrganizer(TripMember member) {
        if (member.getRole() == TripRole.ORGANIZER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The organizer cannot be removed, leave the trip, or change role");
        }
    }

    private void requireTripExists(ObjectId tripId) {
        if (!tripRepository.existsById(tripId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found");
        }
    }
}

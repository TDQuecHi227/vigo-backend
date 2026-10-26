package com.vigo_be.modules.trip.service;

import java.util.List;

import com.vigo_be.modules.trip.dto.response.TripMemberResponse;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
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
    private final TripMapper tripMapper;

    public List<TripMemberResponse> getTripMembers(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        requireTripExists(id);
        requireMember(id, userId);
        return tripMemberRepository.findByTripId(id).stream().map(tripMapper::toResponse).toList();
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
        TripMember member = findMember(id, targetId);
        requireNotOrganizer(member);
        member.setRole(role);
        return tripMapper.toResponse(tripMemberRepository.save(member));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void removeMember(String tripId, String currentUserId, String memberUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId actorId = TripIds.parse(currentUserId, "User ID");
        ObjectId targetId = TripIds.parse(memberUserId, "Member user ID");
        requireTripExists(id);
        requireOrganizer(id, actorId);
        TripMember member = findMember(id, targetId);
        requireNotOrganizer(member);
        tripMemberRepository.delete(member);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void leaveTrip(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        requireTripExists(id);
        TripMember member = requireMember(id, userId);
        requireNotOrganizer(member);
        tripMemberRepository.delete(member);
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

package com.vigo_be.modules.trip.access;

import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@RequiredArgsConstructor
public class TripInvitationAccess {

    private final TripMemberRepository tripMemberRepository;

    public void requireCanInvite(ObjectId tripId, ObjectId actorId) {
        if (requireCanListInvitations(tripId, actorId).getRole() != TripRole.ORGANIZER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Chỉ trưởng nhóm được tạo lời mời");
        }
    }

    public TripMember requireCanListInvitations(
            ObjectId tripId,
            ObjectId actorId) {

        TripMember actor = tripMemberRepository
                .findByTripIdAndUserId(tripId, actorId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this trip"
                ));

        if (actor.getRole() != TripRole.ORGANIZER
                && actor.getRole() != TripRole.MEMBER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Organizer or member permission is required"
            );
        }

        return actor;
    }

    public boolean canManage(
            TripMember actor,
            TripInvitation invitation) {

        if (actor.getRole() == TripRole.ORGANIZER) {
            return true;
        }

        return actor.getRole() == TripRole.MEMBER
                && actor.getUserId() != null
                && actor.getUserId().equals(invitation.getCreatedBy());
    }

    public void requireCanManage(
            ObjectId tripId,
            ObjectId actorId,
            TripInvitation invitation) {

        TripMember actor = requireCanListInvitations(tripId, actorId);

        if (!canManage(actor, invitation)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You can only manage invitations you created"
            );
        }
    }
}

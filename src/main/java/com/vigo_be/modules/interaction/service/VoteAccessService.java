package com.vigo_be.modules.interaction.service;

import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.interaction.service.contract.ItineraryAccess;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

/** Gom kiểm tra quyền/điểm nối để các thao tác Vote dùng cùng một quy tắc dễ đọc. */
@Service
@RequiredArgsConstructor
public class VoteAccessService {

    private final TripMemberRepository members;
    private final Optional<ItineraryAccess> itineraryAccess;
    private final Optional<TripCollaborationGuard> collaborationGuard;
    private final Optional<PlaceLookup> placeLookup;

    public TripMember requireMember(ObjectId tripId, ObjectId actorId) {
        TripMember member = members.findByTripIdAndUserId(tripId, actorId).orElseThrow(InteractionException::forbidden);
        if (member.getId() == null || member.getRole() == null || !tripId.equals(member.getTripId())
                || !actorId.equals(member.getUserId())) {
            throw InteractionException.dataNotReady();
        }
        return member;
    }

    public TripMember requireWritableMember(ObjectId tripId, ObjectId actorId) {
        TripMember member = requireMember(tripId, actorId);
        if (member.getRole() != TripMember.TripRole.ORGANIZER && member.getRole() != TripMember.TripRole.MEMBER) {
            throw InteractionException.forbidden();
        }
        return member;
    }

    public InteractionItem requireReadableItem(ObjectId tripId, ObjectId itemId, ObjectId actorId) {
        InteractionItem item = requireItinerary().requireReadableItem(tripId, itemId, actorId);
        return matchingItem(item, tripId, itemId);
    }

    public InteractionItem requireWritableItem(ObjectId tripId, ObjectId itemId, ObjectId actorId) {
        InteractionItem item = requireItinerary().requireWritableItem(tripId, itemId, actorId);
        return matchingItem(item, tripId, itemId);
    }

    public void acquireGuard(ObjectId tripId) {
        requireItinerary();
        collaborationGuard.orElseThrow(InteractionException::integrationNotConfigured).acquire(tripId);
    }

    public void requireSelectedPlace(ObjectId placeId) {
        placeLookup.orElseThrow(InteractionException::integrationNotConfigured).requireSelectedPlace(placeId);
    }

    public void requireOrganizer(ObjectId tripId, ObjectId actorId) {
        if (requireMember(tripId, actorId).getRole() != TripMember.TripRole.ORGANIZER) {
            throw InteractionException.forbidden();
        }
    }

    public InteractionItem confirmPlace(ObjectId tripId, ObjectId itemId, ObjectId actorId,
                                        ObjectId placeId, long expectedVersion) {
        return matchingItem(requireItinerary().confirmPlace(tripId, itemId, actorId, placeId, expectedVersion),
                tripId, itemId);
    }

    private ItineraryAccess requireItinerary() {
        return itineraryAccess.orElseThrow(InteractionException::integrationNotConfigured);
    }

    private InteractionItem matchingItem(InteractionItem item, ObjectId tripId, ObjectId itemId) {
        if (item == null || !tripId.equals(item.getTripId()) || !itemId.equals(item.getItemId()) || item.getVersion() < 1) {
            throw InteractionException.dataNotReady();
        }
        return item;
    }
}

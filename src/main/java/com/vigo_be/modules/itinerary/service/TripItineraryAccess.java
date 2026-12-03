package com.vigo_be.modules.itinerary.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.InteractionValidation;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.interaction.service.contract.ItineraryAccess;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TripItineraryAccess implements ItineraryAccess {
    private final TripRepository trips;
    private final TripMemberRepository members;
    private final TripItineraryWriteRepository writes;
    private final TripCollaborationGuard guard;
    private final PlaceLookup places;
    private final TripEventPublisher events;

    @Override
    public InteractionItem requireReadableItem(ObjectId tripId, ObjectId itemId, ObjectId actorUserId) {
        requireMember(tripId, actorUserId, false);
        Trip trip = requireTrip(tripId);
        return snapshot(trip, findItem(trip, itemId));
    }

    @Override
    public InteractionItem requireWritableItem(ObjectId tripId, ObjectId itemId, ObjectId actorUserId) {
        requireMember(tripId, actorUserId, true);
        Trip trip = requireTrip(tripId);
        return snapshot(trip, findItem(trip, itemId));
    }

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public InteractionItem confirmPlace(ObjectId tripId, ObjectId itemId, ObjectId actorUserId,
                                         ObjectId placeId, long expectedItemVersion) {
        requireOrganizer(tripId, actorUserId);
        guard.acquire(tripId);
        requireOrganizer(tripId, actorUserId);
        places.requireSelectedPlace(placeId);
        Trip trip = requireTrip(tripId);
        ItineraryItem item = findItem(trip, itemId);
        InteractionValidation.requireMatchingVersion(item.getVersion(), expectedItemVersion);
        Instant now = Instant.now();
        item.setPlaceId(placeId);
        item.setVersion(item.getVersion() + 1L);
        item.setUpdatedAt(now);
        if (!writes.saveSchedule(trip, trip.getCollaborationVersion(), now)) {
            throw InteractionException.versionConflict();
        }
        events.publishAfterCommit(new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.ITINERARY_UPDATED,
                tripId.toHexString(), itemId.toHexString(), itemId.toHexString(), TripEvent.Action.PLACE_CONFIRMED,
                trip.getCollaborationVersion(), now, List.of(), List.of(itemId.toHexString()), List.of(),
                null, actorUserId.toHexString()));
        return snapshot(trip, item);
    }

    private TripMember requireMember(ObjectId tripId, ObjectId actorId, boolean writable) {
        TripMember member = members.findByTripIdAndUserId(tripId, actorId)
                .orElseThrow(InteractionException::forbidden);
        if (member.getId() == null || !tripId.equals(member.getTripId())
                || !actorId.equals(member.getUserId()) || member.getRole() == null) {
            throw InteractionException.dataNotReady();
        }
        if (writable && member.getRole() != TripMember.TripRole.ORGANIZER
                && member.getRole() != TripMember.TripRole.MEMBER) {
            throw InteractionException.forbidden();
        }
        return member;
    }

    private void requireOrganizer(ObjectId tripId, ObjectId actorId) {
        if (requireMember(tripId, actorId, true).getRole() != TripMember.TripRole.ORGANIZER) {
            throw InteractionException.forbidden();
        }
    }

    private Trip requireTrip(ObjectId tripId) {
        return trips.findById(tripId).orElseThrow(() -> new InteractionException(HttpStatus.NOT_FOUND,
                "TRIP_NOT_FOUND", "Không tìm thấy chuyến đi."));
    }

    private ItineraryItem findItem(Trip trip, ObjectId itemId) {
        if (trip.getItineraryDays() != null) {
            for (ItineraryDay day : trip.getItineraryDays()) {
                if (day.getItems() == null) {
                    continue;
                }
                for (ItineraryItem item : day.getItems()) {
                    if (itemId.equals(item.getId())) {
                        return item;
                    }
                }
            }
        }
        throw new InteractionException(HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND",
                "Không tìm thấy hoạt động trong chuyến đi.");
    }

    private InteractionItem snapshot(Trip trip, ItineraryItem item) {
        return new InteractionItem(trip.getId(), item.getId(), item.getPlaceId(),
                InteractionValidation.requireStoredVersion(item.getVersion()));
    }
}

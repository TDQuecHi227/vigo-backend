package com.vigo_be.modules.interaction.service;

import java.util.Collection;
import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class InteractionWriteSupport {

    private final Optional<TripCollaborationGuard> guard;
    private final TripRepository trips;

    public void acquire(ObjectId tripId) {
        requireIds(tripId);
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Interaction hooks require the caller's active write transaction");
        }
        guard.orElseThrow(InteractionException::integrationNotConfigured).acquire(tripId);
    }

    public long collaborationVersion(ObjectId tripId) {
        Trip trip = trips.findById(tripId).orElseThrow(InteractionException::dataNotReady);
        return InteractionValidation.requireStoredVersion(trip.getCollaborationVersion());
    }

    public void requireIds(ObjectId... ids) {
        for (ObjectId id : ids) {
            if (id == null) {
                throw InteractionException.invalidInput("ID của hook tương tác không được để trống.");
            }
        }
    }

    public void requireItemIds(Collection<ObjectId> itemIds) {
        if (itemIds == null) {
            throw InteractionException.invalidInput("Danh sách itemId không hợp lệ.");
        }
        for (ObjectId itemId : itemIds) {
            requireIds(itemId);
        }
    }
}

package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class MongoTripCollaborationGuard implements TripCollaborationGuard {
    private final TripRepository trips;
    private final MongoTemplate mongo;

    @Override
    public void acquire(ObjectId tripId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Trip guard requires an active MongoDB write transaction");
        }
        // Caller và hook dùng lại cùng guard trong transaction, không tăng version lần nữa.
        GuardSynchronization owned = null;
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof GuardSynchronization guard && guard.owner == this) {
                owned = guard;
                if (guard.tripIds.contains(tripId)) {
                    return;
                }
            }
        }
        Trip trip = trips.findById(tripId).orElseThrow(() -> new InteractionException(
                HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND", "Không tìm thấy chuyến đi."));
        Long version = trip.getCollaborationVersion();
        if (version != null && version < 0) {
            throw InteractionException.dataNotReady();
        }
        long nextVersion = 1L;
        if (version != null) {
            nextVersion = Math.addExact(version, 1L);
        }
        Query query = Query.query(Criteria.where("_id").is(tripId).and("collaborationVersion").is(version));
        Update update = new Update().set("collaborationVersion", nextVersion).set("updatedAt", Instant.now());
        if (mongo.updateFirst(query, update, Trip.class).getMatchedCount() != 1) {
            throw InteractionException.versionConflict();
        }
        if (owned == null) {
            owned = new GuardSynchronization(this);
            TransactionSynchronizationManager.registerSynchronization(owned);
        }
        owned.tripIds.add(tripId);
    }

    // Dữ liệu chỉ gắn với transaction hiện tại, tự kết thúc khi commit/rollback.
    private static class GuardSynchronization implements TransactionSynchronization {
        private final MongoTripCollaborationGuard owner;
        private final Set<ObjectId> tripIds = new HashSet<>();

        private GuardSynchronization(MongoTripCollaborationGuard owner) {
            this.owner = owner;
        }
    }
}

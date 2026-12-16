package com.vigo_be.modules.trip.service;

import com.vigo_be.modules.audit.model.ActivityLog;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.photo.service.TripPhotoCleanup;
import com.vigo_be.modules.trip.repository.TripMemberRemovalRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
public class TripDataCleanup {
    private final MongoTemplate mongo;
    private final TripPhotoCleanup photos;
    private final TripMemberRemovalRepository memberRemovals;

    public void deleteForTrip(ObjectId tripId) {
        Query tripData = Query.query(Criteria.where("tripId").is(tripId));
        photos.deleteForTrip(tripId);
        mongo.remove(tripData, Expense.class);
        mongo.remove(tripData, Settlement.class);
        mongo.remove(tripData, ActivityLog.class);
        memberRemovals.deleteByTripId(tripId);
    }

    public void deleteForItems(ObjectId tripId, List<ObjectId> itemIds) {
        if (itemIds.isEmpty()) {
            return;
        }
        photos.deleteForItems(tripId, itemIds);
        mongo.updateMulti(Query.query(Criteria.where("tripId").is(tripId).and("itineraryItemId").in(itemIds)),
                new Update().unset("itineraryItemId"), Expense.class);
    }
}

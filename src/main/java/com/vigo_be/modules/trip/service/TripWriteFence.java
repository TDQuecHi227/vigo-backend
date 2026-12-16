package com.vigo_be.modules.trip.service;

import com.vigo_be.modules.trip.model.Trip;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class TripWriteFence {
    private final MongoTemplate mongo;

    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public boolean touchExistingTrip(ObjectId tripId) {
        // Buộc ghi cùng document với luồng xóa để MongoDB phát hiện xung đột,
        // đồng thời giữ nguyên phiên bản lịch trình mà client đang dùng.
        return mongo.updateFirst(Query.query(Criteria.where("_id").is(tripId)),
                new Update().set("relatedDataWriteId", new ObjectId()), Trip.class)
                .getMatchedCount() == 1;
    }
}

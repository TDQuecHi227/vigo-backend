package com.vigo_be.modules.audit.repository;

import com.vigo_be.modules.audit.model.ActivityLog;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ActivityLogRepository extends MongoRepository<ActivityLog, ObjectId> {
    Page<ActivityLog> findByTripIdOrderByCreatedAtDescIdDesc(ObjectId tripId, Pageable pageable);

    boolean existsByEventId(String eventId);
}

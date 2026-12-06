package com.vigo_be.modules.notification.repository;

import com.vigo_be.modules.notification.model.Notification;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends MongoRepository<Notification, ObjectId> {
    Page<Notification> findByUserIdOrderByCreatedAtDescIdDesc(ObjectId userId, Pageable pageable);

    long countByUserIdAndIsReadFalse(ObjectId userId);

    Optional<Notification> findByIdAndUserId(ObjectId id, ObjectId userId);

    List<Notification> findByUserIdAndIsReadFalse(ObjectId userId);

    boolean existsByEventIdAndUserId(String eventId, ObjectId userId);
}

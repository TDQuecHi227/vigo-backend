package com.vigo_be.modules.audit.service;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.audit.dto.ActivityLogResponse;
import com.vigo_be.modules.audit.model.ActivityLog;
import com.vigo_be.modules.audit.repository.ActivityLogRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.service.TripWriteFence;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ActivityLogService {
    private final ActivityLogRepository activityLogs;
    private final TripMemberRepository members;
    private final TripWriteFence tripWriteFence;

    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public void recordTripEvent(TripEvent event) {
        ObjectId tripId = parseId(event.getTripId(), "tripId");
        if (activityLogs.existsByEventId(event.getEventId())) {
            return;
        }
        if (!tripWriteFence.touchExistingTrip(tripId)) {
            return;
        }
        ActivityLog log = new ActivityLog();
        log.setId(new ObjectId());
        log.setEventId(event.getEventId());
        log.setTripId(tripId);
        log.setActorId(parseOptionalId(event.getActorUserId()));
        log.setAction(event.getAction().name());
        log.setEntityType(event.getType().name());
        log.setEntityId(parseOptionalId(event.getEntityId()));
        log.setDescription(description(event));
        log.setCreatedAt(event.getOccurredAt());
        activityLogs.insert(log);
    }

    public void record(ObjectId actorId, ObjectId tripId, String action,
                       String entityType, ObjectId entityId, String description) {
        record(actorId, tripId, null, action, entityType, entityId, description);
    }

    /** Entry point for other modules; eventId makes retries safe when the source operation is delivered again. */
    public void record(ObjectId actorId, ObjectId tripId, String eventId, String action,
                       String entityType, ObjectId entityId, String description) {
        if (eventId != null && activityLogs.existsByEventId(eventId)) {
            return;
        }
        ActivityLog log = new ActivityLog();
        log.setId(new ObjectId());
        log.setEventId(eventId);
        log.setActorId(actorId);
        log.setTripId(tripId);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setDescription(description);
        log.setCreatedAt(Instant.now());
        try {
            activityLogs.insert(log);
        } catch (DuplicateKeyException exception) {
            // Concurrent retries may pass the exists check at the same time.
            if (eventId == null) {
                throw exception;
            }
        }
    }

    public Page<ActivityLogResponse> listForTrip(String tripId, String userId, int page, int size) {
        ObjectId parsedTripId = parseId(tripId, "tripId");
        ObjectId actorId = parseId(userId, "userId");
        if (members.findByTripIdAndUserId(parsedTripId, actorId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Bạn không phải thành viên của chuyến đi này.");
        }
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải từ 0; size phải từ 1 đến 50.");
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "_id"));
        Page<ActivityLog> result = activityLogs.findByTripIdOrderByCreatedAtDescIdDesc(parsedTripId, pageable);
        return new PageImpl<>(result.getContent().stream().map(this::toResponse).toList(),
                pageable, result.getTotalElements());
    }

    private String description(TripEvent event) {
        return switch (event.getType()) {
            case COMMENT_CREATED -> "Thành viên đã thêm bình luận.";
            case COMMENT_UPDATED -> "Thành viên đã sửa bình luận.";
            case COMMENT_DELETED -> "Thành viên đã xóa bình luận.";
            case VOTE_UPDATED -> "Thành viên đã cập nhật bình chọn địa điểm.";
            case TRIP_UPDATED -> "Trưởng nhóm đã cập nhật thông tin chuyến đi.";
            case ITINERARY_UPDATED -> "Thành viên đã cập nhật lịch trình.";
            case MEMBERSHIP_UPDATED -> "Thông tin thành viên chuyến đi đã thay đổi.";
            case FINANCE_UPDATED -> "Thông tin chi tiêu chuyến đi đã thay đổi.";
        };
    }

    private ActivityLogResponse toResponse(ActivityLog log) {
        return new ActivityLogResponse(
                log.getId().toHexString(),
                log.getActorId() == null ? null : log.getActorId().toHexString(),
                log.getTripId() == null ? null : log.getTripId().toHexString(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId() == null ? null : log.getEntityId().toHexString(),
                log.getDescription(),
                log.getCreatedAt());
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }

    private ObjectId parseOptionalId(String value) {
        return value == null || !ObjectId.isValid(value) ? null : new ObjectId(value);
    }
}

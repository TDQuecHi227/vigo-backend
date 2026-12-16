package com.vigo_be.modules.notification.service;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.notification.dto.NotificationResponse;
import com.vigo_be.modules.notification.model.Notification;
import com.vigo_be.modules.notification.model.Notification.NotificationType;
import com.vigo_be.modules.notification.repository.NotificationRepository;
import com.vigo_be.modules.trip.model.TripMember;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationRepository notifications;

    public Page<NotificationResponse> listForUser(String userId, int page, int size) {
        ObjectId actorId = parseId(userId, "userId");
        Pageable pageable = pageRequest(page, size);
        Page<Notification> result = notifications.findByUserIdOrderByCreatedAtDescIdDesc(actorId, pageable);
        return mapPage(result, pageable);
    }

    public long countUnread(String userId) {
        return notifications.countByUserIdAndIsReadFalse(parseId(userId, "userId"));
    }

    public NotificationResponse markRead(String userId, String notificationId) {
        ObjectId actorId = parseId(userId, "userId");
        ObjectId parsedNotificationId = parseId(notificationId, "notificationId");
        Notification notification = notifications.findByIdAndUserId(parsedNotificationId, actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy thông báo."));
        if (!Boolean.TRUE.equals(notification.getIsRead())) {
            notification.setIsRead(true);
            notification.setReadAt(Instant.now());
            notification = notifications.save(notification);
        }
        return toResponse(notification);
    }

    public long markAllRead(String userId) {
        ObjectId actorId = parseId(userId, "userId");
        List<Notification> unread = notifications.findByUserIdAndIsReadFalse(actorId);
        Instant now = Instant.now();
        for (Notification notification : unread) {
            notification.setIsRead(true);
            notification.setReadAt(now);
        }
        notifications.saveAll(unread);
        return unread.size();
    }

    /** Entry point for modules such as Finance to create an in-app notification. */
    public void createForUser(ObjectId userId, ObjectId tripId, String eventId,
            NotificationType type, String message,
            String entityType, ObjectId entityId) {
        if (eventId != null && notifications.existsByEventIdAndUserId(eventId, userId)) {
            return;
        }
        Notification notification = new Notification();
        notification.setId(new ObjectId());
        notification.setUserId(userId);
        notification.setTripId(tripId);
        notification.setEventId(eventId);
        notification.setType(type);
        notification.setMessage(message);
        notification.setIsRead(false);
        notification.setCreatedAt(Instant.now());
        notification.setEntityType(entityType);
        notification.setEntityId(entityId);
        try {
            notifications.insert(notification);
        } catch (org.springframework.dao.DuplicateKeyException ignored) {
            // A retry with the same source event has already created this notification.
        }
    }

    public void notifyTripMembers(TripEvent event, List<TripMember> members) {
        NotificationType type = notificationType(event);
        if (type == null) {
            return;
        }
        ObjectId actorId = event.getActorUserId() != null && ObjectId.isValid(event.getActorUserId())
                ? new ObjectId(event.getActorUserId())
                : null;
        ObjectId tripId = new ObjectId(event.getTripId());
        ObjectId entityId = ObjectId.isValid(event.getEntityId()) ? new ObjectId(event.getEntityId()) : null;

        for (TripMember member : members) {
            if (member.getUserId() == null || member.getUserId().equals(actorId)
                    || notifications.existsByEventIdAndUserId(event.getEventId(), member.getUserId())) {
                continue;
            }
            Notification notification = new Notification();
            notification.setId(new ObjectId());
            notification.setUserId(member.getUserId());
            notification.setTripId(tripId);
            notification.setEventId(event.getEventId());
            notification.setType(type);
            notification.setMessage(message(event));
            notification.setIsRead(false);
            notification.setCreatedAt(event.getOccurredAt());
            notification.setEntityType(event.getType().name());
            notification.setEntityId(entityId);
            try {
                notifications.insert(notification);
            } catch (org.springframework.dao.DuplicateKeyException ignored) {
                // Another delivery already created this event for this recipient.
            }
        }
    }

    private NotificationType notificationType(TripEvent event) {
        return switch (event.getType()) {
            case COMMENT_CREATED -> NotificationType.COMMENT_ADDED;
            case VOTE_UPDATED -> NotificationType.VOTE_RESULT;
            case MEMBERSHIP_UPDATED -> NotificationType.MEMBER_JOINED;
            case ITINERARY_UPDATED -> NotificationType.ITINERARY_CHANGED;
            case TRIP_UPDATED, COMMENT_UPDATED, COMMENT_DELETED -> null;
            case FINANCE_UPDATED -> NotificationType.FINANCE_UPDATED;
        };
    }

    private String message(TripEvent event) {
        return switch (event.getType()) {
            case COMMENT_CREATED -> "Có bình luận mới trong chuyến đi.";
            case VOTE_UPDATED -> "Bình chọn địa điểm trong chuyến đi vừa được cập nhật.";
            case MEMBERSHIP_UPDATED -> "Thành viên chuyến đi vừa được cập nhật.";
            case TRIP_UPDATED -> "Thông tin chuyến đi vừa được cập nhật.";
            case ITINERARY_UPDATED -> "Lịch trình chuyến đi vừa được cập nhật.";
            case COMMENT_UPDATED -> "Bình luận trong chuyến đi vừa được chỉnh sửa.";
            case COMMENT_DELETED -> "Bình luận trong chuyến đi đã bị xóa.";
            case FINANCE_UPDATED -> "Ngân sách trong chuyến đi vừa được cập nhật.";
        };
    }

    private Page<NotificationResponse> mapPage(Page<Notification> source, Pageable pageable) {
        return new PageImpl<>(source.getContent().stream().map(this::toResponse).toList(),
                pageable, source.getTotalElements());
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId().toHexString(),
                notification.getTripId() == null ? null : notification.getTripId().toHexString(),
                notification.getEventId(),
                notification.getType(),
                notification.getMessage(),
                Boolean.TRUE.equals(notification.getIsRead()),
                notification.getEntityType(),
                notification.getEntityId() == null ? null : notification.getEntityId().toHexString(),
                notification.getCreatedAt());
    }

    private Pageable pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải từ 0; size phải từ 1 đến 50.");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "_id"));
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }
}

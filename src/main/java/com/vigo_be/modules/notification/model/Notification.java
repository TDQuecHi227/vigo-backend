package com.vigo_be.modules.notification.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "notifications")
@CompoundIndex(name = "notification_user_inbox", def = "{'userId': 1, 'createdAt': -1}")
@CompoundIndex(name = "notification_event_recipient_unique", def = "{'eventId': 1, 'userId': 1}",
        unique = true, partialFilter = "{'eventId': {'$type': 'string'}}")
public class Notification {

    @Id
    private ObjectId id;

    private ObjectId userId;
    private ObjectId tripId;
    private String eventId;
    private NotificationType type;
    private String message;
    private Boolean isRead;
    private Instant readAt;
    private Instant createdAt;

    private String entityType;
    private ObjectId entityId;

    public enum NotificationType {
        COMMENT_ADDED,
        VOTE_RESULT,
        INVITATION_RECEIVED,
        MEMBER_JOINED,
        ITINERARY_CHANGED,
        EXPENSE_ADDED,
        FINANCE_UPDATED,
        REPORT_UPDATED
    }
}

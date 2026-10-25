package com.vigo_be.modules.notification.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "notifications")
public class Notification {

    @Id
    private ObjectId id;

    private ObjectId userId;
    private ObjectId tripId;
    private NotificationType type;
    private String message;
    private Boolean isRead;
    private Instant createdAt;

    public enum NotificationType {
        COMMENT_ADDED,
        VOTE_RESULT,
        INVITATION_RECEIVED,
        MEMBER_JOINED,
        ITINERARY_CHANGED,
        EXPENSE_ADDED
    }
}

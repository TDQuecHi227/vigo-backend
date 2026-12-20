package com.vigo_be.modules.notification.service;

import com.vigo_be.modules.notification.model.Notification;
import com.vigo_be.modules.notification.repository.NotificationRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {
    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000001");
    private static final ObjectId OTHER_USER_ID = new ObjectId("64b000000000000000000002");
    private static final ObjectId NOTIFICATION_ID = new ObjectId("64b000000000000000000003");

    @Mock
    private NotificationRepository notifications;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void markReadMarksOnlyNotificationOwnedByCurrentUser() {
        Notification notification = unreadNotification(USER_ID);
        when(notifications.findByIdAndUserId(NOTIFICATION_ID, USER_ID)).thenReturn(Optional.of(notification));
        when(notifications.save(notification)).thenReturn(notification);

        var response = notificationService.markRead(USER_ID.toHexString(), NOTIFICATION_ID.toHexString());

        assertTrue(response.read());
        assertNotNull(notification.getReadAt());
        verify(notifications).save(notification);
        verify(notifications).findByIdAndUserId(NOTIFICATION_ID, USER_ID);
    }

    @Test
    void markReadReturnsNotFoundWhenNotificationBelongsToAnotherUser() {
        when(notifications.findByIdAndUserId(NOTIFICATION_ID, OTHER_USER_ID)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> notificationService.markRead(OTHER_USER_ID.toHexString(), NOTIFICATION_ID.toHexString()));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(notifications, never()).save(any(Notification.class));
    }

    @Test
    void unreadCountIsScopedToCurrentUser() {
        when(notifications.countByUserIdAndIsReadFalse(USER_ID)).thenReturn(4L);

        long count = notificationService.countUnread(USER_ID.toHexString());

        assertEquals(4L, count);
        verify(notifications).countByUserIdAndIsReadFalse(USER_ID);
    }

    private Notification unreadNotification(ObjectId userId) {
        Notification notification = new Notification();
        notification.setId(NOTIFICATION_ID);
        notification.setUserId(userId);
        notification.setIsRead(false);
        notification.setCreatedAt(Instant.now());
        return notification;
    }
}

package com.vigo_be.modules.notification.controller;

import com.vigo_be.modules.notification.dto.NotificationResponse;
import com.vigo_be.modules.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService notifications;

    @GetMapping
    public PagedModel<NotificationResponse> list(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<NotificationResponse> result = notifications.listForUser(authentication.getName(), page, size);
        return new PagedModel<>(result);
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(Authentication authentication) {
        return new UnreadCountResponse(notifications.countUnread(authentication.getName()));
    }

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markRead(
            Authentication authentication,
            @PathVariable String notificationId) {
        return notifications.markRead(authentication.getName(), notificationId);
    }

    @PatchMapping("/read-all")
    public ReadAllResponse markAllRead(Authentication authentication) {
        return new ReadAllResponse(notifications.markAllRead(authentication.getName()));
    }

    public record UnreadCountResponse(long count) { }
    public record ReadAllResponse(long updatedCount) { }
}

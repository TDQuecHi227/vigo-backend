package com.vigo_be.modules.notification.service;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.audit.service.ActivityLogService;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class TripNotificationEventListener {
    private final NotificationService notifications;
    private final ActivityLogService activityLogs;
    private final TripMemberRepository members;

    @EventListener
    public void onTripEvent(TripEvent event) {
        if (!ObjectId.isValid(event.getTripId())) {
            return;
        }
        try {
            activityLogs.recordTripEvent(event);
        } catch (DuplicateKeyException exception) {
            // Unique event indexes make duplicate delivery safe after retries.
            log.debug("Trip notification event already recorded; eventId={}", event.getEventId());
        } catch (RuntimeException exception) {
            log.warn("Could not persist trip activity log; eventId={}, errorType={}",
                    event.getEventId(), exception.getClass().getSimpleName());
        }
        try {
            notifications.notifyTripMembers(event, members.findByTripId(new ObjectId(event.getTripId())));
        } catch (RuntimeException exception) {
            // Trip writes already committed before this event is delivered.
            log.warn("Could not persist trip notifications; eventId={}, errorType={}",
                    event.getEventId(), exception.getClass().getSimpleName());
        }
    }
}

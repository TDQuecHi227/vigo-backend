package com.vigo_be.infrastructure.sse;

import java.util.Objects;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Đăng ký event với transaction; việc gửi ra SseEmitter sẽ được nối vào ở phase 6.
 * Listener nhận application event trực tiếp (@EventListener): event đã phát sau commit,
 * không đăng ký thêm một TransactionalEventListener chờ commit lần thứ hai.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApplicationTripEventPublisher implements TripEventPublisher {

    private final ApplicationEventPublisher applicationEvents;

    @Override
    public void publishAfterCommit(TripEvent event) {
        Objects.requireNonNull(event, "event is required");

        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Trip events require an active write transaction");
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    applicationEvents.publishEvent(event);
                } catch (RuntimeException exception) {
                    // DB đã commit. Không trả lỗi ghi để client retry rồi tạo bình luận trùng.
                    // Không log nội dung bình luận hoặc thông tin tài khoản.
                    log.warn("Trip event delivery failed after commit; eventId={}, errorType={}",
                            event.getEventId(), exception.getClass().getSimpleName());
                }
            }
        });
    }
}

package com.vigo_be.infrastructure.sse;

/**
 * A và B dùng chung điểm phát này. Phase 2 đăng ký application event sau commit;
 * phase 6 nối listener gửi ra SseEmitter.
 * Khi có transaction, đăng ký gửi sau commit; rollback không được gửi event.
 * Caller không có transaction ghi phải bị từ chối, không tự phát ngay.
 * Không dùng implementation no-op trong production.
 */
public interface TripEventPublisher {

    void publishAfterCommit(TripEvent event);
}

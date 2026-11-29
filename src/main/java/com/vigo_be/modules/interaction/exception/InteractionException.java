package com.vigo_be.modules.interaction.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class InteractionException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public InteractionException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static InteractionException invalidInput(String message) {
        return new InteractionException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", message);
    }

    public static InteractionException versionConflict() {
        return new InteractionException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                "Dữ liệu đã thay đổi. Vui lòng tải lại trước khi tiếp tục.");
    }

    public static InteractionException dataNotReady() {
        return new InteractionException(HttpStatus.SERVICE_UNAVAILABLE, "INTERACTION_DATA_NOT_READY",
                "Dữ liệu tương tác chưa được cập nhật đầy đủ. Vui lòng liên hệ quản trị viên.");
    }

    public static InteractionException forbidden() {
        return new InteractionException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                "Bạn không có quyền thực hiện thao tác này trong chuyến đi.");
    }

    public static InteractionException commentNotFound() {
        return new InteractionException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND",
                "Không tìm thấy bình luận trong chuyến đi.");
    }

    public static InteractionException integrationNotConfigured() {
        return new InteractionException(HttpStatus.SERVICE_UNAVAILABLE, "INTERACTION_NOT_CONFIGURED",
                "Chức năng tương tác chưa được kết nối đầy đủ với lịch trình.");
    }

    public static InteractionException voteNotFound() {
        return new InteractionException(HttpStatus.NOT_FOUND, "VOTE_NOT_FOUND", "Không tìm thấy Vote trong chuyến đi.");
    }

    public static InteractionException voteClosed() {
        return new InteractionException(HttpStatus.CONFLICT, "VOTE_CLOSED", "Vote đã dừng nhận địa điểm và phiếu bầu.");
    }

    public static InteractionException optionNotEligible() {
        return new InteractionException(HttpStatus.CONFLICT, "OPTION_NOT_ELIGIBLE", "Lựa chọn không thuộc Vote hiện tại.");
    }

    public static InteractionException collaborationBusy() {
        return new InteractionException(HttpStatus.SERVICE_UNAVAILABLE, "COLLABORATION_BUSY",
                "Chưa thể hoàn tất ghi dữ liệu. Vui lòng tải lại hoặc thử lại cùng Idempotency-Key.");
    }

    public static InteractionException idempotencyKeyReused() {
        return new InteractionException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                "Idempotency-Key đã được dùng cho nội dung khác.");
    }
}

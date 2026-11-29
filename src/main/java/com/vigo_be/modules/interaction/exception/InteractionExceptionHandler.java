package com.vigo_be.modules.interaction.exception;

import com.vigo_be.common.dto.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Chỉ xử lý exception riêng của interaction, không thay đổi lỗi API Sprint 1.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class InteractionExceptionHandler {

    @ExceptionHandler(InteractionException.class)
    public ResponseEntity<ApiResponse<Void>> handleInteractionException(InteractionException exception) {
        ApiResponse<Void> response = ApiResponse.error(exception.getCode(), exception.getMessage());
        return ResponseEntity.status(exception.getStatus()).body(response);
    }
}

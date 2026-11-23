package com.vigo_be.infrastructure.sse;

import java.io.IOException;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.interaction.controller.TripEventsController;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = TripEventsController.class)
public class TripStreamExceptionHandler {

    @ExceptionHandler(TripStreamException.class)
    public ResponseEntity<ApiResponse<Void>> denied(TripStreamException exception) {
        return ResponseEntity.status(exception.getStatus()).contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.error(exception.getCode(), exception.getMessage()));
    }

    @ExceptionHandler({IOException.class, AsyncRequestTimeoutException.class})
    public ResponseEntity<ApiResponse<Void>> streamEnded(Exception exception, HttpServletResponse response) {
        if (response.isCommitted()) {
            return null;
        }
        return ResponseEntity.status(503).contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.error("STREAM_UNAVAILABLE", "Kết nối SSE đã kết thúc. Vui lòng kiểm tra quyền trước khi kết nối lại."));
    }
}

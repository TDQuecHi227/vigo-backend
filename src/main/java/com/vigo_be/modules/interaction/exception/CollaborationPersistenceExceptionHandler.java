package com.vigo_be.modules.interaction.exception;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.finance.controller.FinanceController;
import com.vigo_be.modules.interaction.controller.CommentController;
import com.vigo_be.modules.itinerary.controller.ItineraryController;
import com.vigo_be.modules.trip.controller.TripController;
import com.vigo_be.modules.trip.controller.TripMemberController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Sau rollback, trả lỗi tạm thời rõ ràng khi các writer tranh chấp cùng Trip. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {CommentController.class, FinanceController.class,
        ItineraryController.class, TripController.class, TripMemberController.class})
public class CollaborationPersistenceExceptionHandler {
    @ExceptionHandler(TransientDataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> concurrentWriteFailure(TransientDataAccessException exception) {
        InteractionException failure = InteractionException.collaborationBusy();
        return ResponseEntity.status(failure.getStatus())
                .body(ApiResponse.error(failure.getCode(), "Chuyến đi đang được cập nhật. Vui lòng tải lại trước khi thử lại."));
    }
}

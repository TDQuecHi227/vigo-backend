package com.vigo_be.modules.finance.exception;

import com.mongodb.MongoException;
import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.common.exception.GlobalExceptionHandler;
import com.vigo_be.modules.finance.controller.FinanceController;
import com.vigo_be.modules.interaction.exception.CollaborationPersistenceExceptionHandler;
import com.vigo_be.modules.trip.controller.TripMemberController;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {FinanceController.class, TripMemberController.class})
@RequiredArgsConstructor
public class FinancePersistenceExceptionHandler {
    private static final int MONGO_WRITE_CONFLICT = 112;

    private final CollaborationPersistenceExceptionHandler collaborationErrors;
    private final GlobalExceptionHandler globalErrors;

    @ExceptionHandler({DataAccessException.class, TransactionException.class, MongoException.class})
    public ResponseEntity<ApiResponse<Void>> handleWriteFailure(RuntimeException exception) {
        TransientDataAccessException transientFailure = null;
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            // Spring Data can wrap a MongoDB WriteConflict in DataIntegrityViolationException.
            if (cause instanceof MongoException mongo && mongo.getCode() == MONGO_WRITE_CONFLICT) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(ApiResponse.error("CONFLICT", "Chuyến đi đang được cập nhật. Vui lòng tải lại và thử lại."));
            }
            if (cause instanceof TransientDataAccessException transientCause) {
                transientFailure = transientCause;
            }
        }
        if (transientFailure != null) {
            return collaborationErrors.concurrentWriteFailure(transientFailure);
        }
        return globalErrors.unexpected(exception);
    }
}

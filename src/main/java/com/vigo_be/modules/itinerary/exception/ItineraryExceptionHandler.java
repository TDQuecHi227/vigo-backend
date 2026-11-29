package com.vigo_be.modules.itinerary.exception;

import com.mongodb.MongoException;
import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.itinerary.controller.ItineraryController;
import com.vigo_be.modules.place.exception.PlaceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import com.vigo_be.modules.trip.controller.TripController;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RestControllerAdvice(
        assignableTypes = {
                ItineraryController.class,
                TripController.class
        }
)
public class ItineraryExceptionHandler {

    @ExceptionHandler(PlaceException.class)
    public ResponseEntity<ApiResponse<Void>> handlePlaceException(
            PlaceException ex
    ) {
        return ResponseEntity.status(ex.getStatus())
                .body(ApiResponse.error(
                        ex.getCode(),
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(ItineraryConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handleConflict(
            ItineraryConflictException ex
    ) {
        return ResponseEntity.status(409)
                .body(ApiResponse.error(
                        ex.getCode(),
                        ex.getMessage()
                ));
    }

    @ExceptionHandler({
            DataAccessException.class,
            TransactionException.class,
            MongoException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleDatabaseError(
            RuntimeException ex
    ) {
        boolean transientFailure = false;

        for (Throwable cause = ex;
             cause != null;
             cause = cause.getCause()) {

            if (cause instanceof OptimisticLockingFailureException
                    || (cause instanceof MongoException mongo
                    && mongo.getCode() == 112)) {

                return ResponseEntity.status(409)
                        .body(ApiResponse.error(
                                "VERSION_CONFLICT",
                                "Dữ liệu đã thay đổi. Vui lòng tải lại."
                        ));
            }

            if (cause instanceof MongoException mongo
                    && mongo.hasErrorLabel(
                            MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL
                    )) {
                transientFailure = true;
            }
        }

        if (transientFailure) {
            return ResponseEntity.status(503)
                    .body(ApiResponse.error(
                            "COLLABORATION_BUSY",
                            "Tạm thời chưa thể lưu. Vui lòng tải lại dữ liệu."
                    ));
        }

        log.error("Itinerary database request failed", ex);

        return ResponseEntity.internalServerError()
                .body(ApiResponse.error(
                        "INTERNAL_ERROR",
                        "Đã xảy ra lỗi hệ thống"
                ));
    }
}
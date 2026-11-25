package com.vigo_be.modules.place.exception;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.place.controller.PlaceController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Order(Ordered.HIGHEST_PRECEDENCE + 2)
@RestControllerAdvice(assignableTypes = PlaceController.class)
public class PlaceExceptionHandler {
    @ExceptionHandler(PlaceException.class)
    public ResponseEntity<ApiResponse<Void>> handle(PlaceException ex) {
        return ResponseEntity.status(ex.getStatus()).body(ApiResponse.error(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler({BindException.class, MissingServletRequestParameterException.class,
            HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<ApiResponse<Void>> invalidInput(Exception ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error("INVALID_INPUT",
                "Thông tin địa điểm hoặc phạm vi tìm kiếm không hợp lệ."));
    }
}

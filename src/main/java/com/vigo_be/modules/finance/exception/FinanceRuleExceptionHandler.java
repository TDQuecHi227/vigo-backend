package com.vigo_be.modules.finance.exception;

import com.vigo_be.common.dto.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class FinanceRuleExceptionHandler {
    @ExceptionHandler(FinanceRuleException.class)
    public ResponseEntity<ApiResponse<Void>> handleFinanceRule(FinanceRuleException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(ApiResponse.error(exception.getCode(), exception.getMessage()));
    }
}

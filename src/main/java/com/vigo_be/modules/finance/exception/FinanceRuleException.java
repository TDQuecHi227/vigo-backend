package com.vigo_be.modules.finance.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class FinanceRuleException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public FinanceRuleException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}

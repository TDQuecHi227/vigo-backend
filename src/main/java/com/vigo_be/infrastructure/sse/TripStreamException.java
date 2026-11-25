package com.vigo_be.infrastructure.sse;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class TripStreamException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public TripStreamException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}

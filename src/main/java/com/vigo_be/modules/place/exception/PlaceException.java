package com.vigo_be.modules.place.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class PlaceException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public PlaceException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static PlaceException invalid(String message) {
        return new PlaceException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", message);
    }
}

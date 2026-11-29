package com.vigo_be.modules.itinerary.exception;

import lombok.Getter;

@Getter
public class ItineraryConflictException extends RuntimeException {

    private final String code;

    public ItineraryConflictException(
            String code,
            String message
    ) {
        super(message);
        this.code = code;
    }
}
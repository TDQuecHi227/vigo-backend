package com.vigo_be.modules.trip.service;

import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class TripIds {

    private TripIds() {
    }

    static ObjectId parse(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is invalid");
        }
        return new ObjectId(value);
    }
}

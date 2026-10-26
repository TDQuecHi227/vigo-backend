package com.vigo_be.modules.trip.controller;

import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

final class TripAuthentication {

    private TripAuthentication() {
    }

    static String currentUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        String userId = authentication.getName();
        if (userId == null || !ObjectId.isValid(userId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated principal must contain a valid user ID");
        }
        return userId;
    }
}

package com.vigo_be.modules.interaction.controller;

import com.vigo_be.modules.interaction.exception.InteractionException;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;

final class InteractionAuthentication {

    private InteractionAuthentication() {
    }

    static String currentUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw unauthorized();
        }

        String userId = authentication.getName();
        if (userId == null || !ObjectId.isValid(userId)) {
            throw unauthorized();
        }

        return userId;
    }

    private static InteractionException unauthorized() {
        return new InteractionException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Vui lòng đăng nhập để tiếp tục.");
    }
}

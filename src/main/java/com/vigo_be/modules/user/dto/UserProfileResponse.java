package com.vigo_be.modules.user.dto;

import java.time.Instant;

import com.vigo_be.modules.user.model.User;

public record UserProfileResponse(
        String id,
        String displayName,
        String email,
        User.AuthProvider authProvider,
        User.UserStatus status,
        User.SystemRole systemRole,
        Instant emailVerifiedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId() != null ? user.getId().toHexString() : null,
                user.getDisplayName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.getStatus(),
                user.getSystemRole(),
                user.getEmailVerifiedAt(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}

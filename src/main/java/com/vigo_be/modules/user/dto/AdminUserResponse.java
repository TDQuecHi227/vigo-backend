package com.vigo_be.modules.user.dto;

import com.vigo_be.modules.user.model.User.AuthProvider;
import com.vigo_be.modules.user.model.User.SystemRole;
import com.vigo_be.modules.user.model.User.UserStatus;

import java.time.Instant;

public record AdminUserResponse(
        String id,
        String displayName,
        String email,
        AuthProvider authProvider,
        UserStatus status,
        SystemRole systemRole,
        Instant createdAt) {
}

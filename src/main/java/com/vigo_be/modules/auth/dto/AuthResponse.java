package com.vigo_be.modules.auth.dto;

import com.vigo_be.modules.user.model.User;

public record AuthResponse(String accessToken, String refreshToken, String tokenType,
                           long expiresIn, String sessionId, UserInfo user) {
    public record UserInfo(String id, String displayName, String email, User.AuthProvider authProvider,
                           User.UserStatus status, User.SystemRole systemRole) {
        public static UserInfo from(User user) {
            return new UserInfo(user.getId().toHexString(), user.getDisplayName(), user.getEmail(), user.getAuthProvider(),
                    user.getStatus(), user.getSystemRole());
        }
    }
}

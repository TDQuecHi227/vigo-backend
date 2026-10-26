package com.vigo_be.modules.auth.security;

import com.vigo_be.modules.user.model.User;

public record AuthPrincipal(User user, String sessionId) {
}

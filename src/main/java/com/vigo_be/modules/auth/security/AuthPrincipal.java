package com.vigo_be.modules.auth.security;

import com.vigo_be.modules.user.model.User;
import java.security.Principal;
public record AuthPrincipal(User user, String sessionId) implements Principal {
    @Override
    public String getName() {
        return user.getId().toHexString();
    }

}

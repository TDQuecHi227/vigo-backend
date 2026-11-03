package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;

final class PasswordPolicy {
    private PasswordPolicy() { }

    static void validate(String password, boolean newPassword) {
        if (password == null || password.isBlank() || (newPassword && password.length() < 8)
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD",
                    "Mật khẩu mới cần ít nhất 8 ký tự; mật khẩu không được vượt quá 72 byte UTF-8");
        }
    }
}

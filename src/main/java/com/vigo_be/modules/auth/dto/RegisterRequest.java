package com.vigo_be.modules.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(min = 8, max = 72) String password) {

    public RegisterRequest {
        if (displayName != null) { displayName = displayName.trim(); }
        if (email != null) { email = email.trim(); }
        // Không trim mật khẩu: khoảng trắng có thể là một phần mật khẩu người dùng chọn.
    }
}

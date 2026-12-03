package com.vigo_be.modules.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateUserProfileRequest(
        @NotBlank(message = "Tên hiển thị không được để trống")
        @Size(min = 2, max = 80, message = "Tên hiển thị từ 2 đến 80 ký tự")
        String displayName
) {
    public UpdateUserProfileRequest {
        if (displayName != null) {
            displayName = displayName.trim();
        }
    }
}

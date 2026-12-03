package com.vigo_be.modules.user.controller;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.modules.user.dto.UpdateUserProfileRequest;
import com.vigo_be.modules.user.dto.UserProfileResponse;
import com.vigo_be.modules.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ApiResponse<UserProfileResponse> getProfile(
            @AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.ok(
                "Thông tin hồ sơ người dùng",
                userService.getProfile(principal.user().getId())
        );
    }

    @PatchMapping("/me")
    public ApiResponse<UserProfileResponse> updateProfile(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody UpdateUserProfileRequest request) {
        return ApiResponse.ok(
                "Đã cập nhật thông tin cá nhân",
                userService.updateProfile(principal.user().getId(), request)
        );
    }
}

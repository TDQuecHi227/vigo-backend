package com.vigo_be.modules.auth.controller;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.modules.auth.service.AccountSecurityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AccountSecurityController {
    private final AccountSecurityService security;

    @PostMapping("/verify-email")
    public ApiResponse<Void> verify(@Valid @RequestBody VerifyEmailRequest request) {
        security.verifyEmail(request.email(), request.code());
        return ApiResponse.ok("Đã xác minh email. Bạn có thể đăng nhập", null);
    }

    @PostMapping("/resend-verification")
    public ApiResponse<Void> resend(@Valid @RequestBody EmailRequest request) {
        security.resendVerification(request.email());
        return accepted();
    }

    @PostMapping("/forgot-password")
    public ApiResponse<Void> forgot(@Valid @RequestBody EmailRequest request) {
        security.forgotPassword(request.email());
        return accepted();
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> reset(@Valid @RequestBody ResetPasswordRequest request) {
        security.resetPassword(request.token(), request.newPassword());
        return ApiResponse.ok("Đã đặt lại mật khẩu. Vui lòng đăng nhập lại", null);
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> change(@AuthenticationPrincipal AuthPrincipal principal,
                                    @Valid @RequestBody ChangePasswordRequest request) {
        security.changePassword(principal.user().getId(), request.currentPassword(), request.newPassword());
        return ApiResponse.ok("Đã đổi mật khẩu và đăng xuất tất cả thiết bị. Vui lòng đăng nhập lại", null);
    }

    private ApiResponse<Void> accepted() {
        return ApiResponse.ok("Nếu tài khoản đủ điều kiện, email hướng dẫn sẽ được gửi. Vui lòng kiểm tra hộp thư và thử lại sau nếu chưa nhận được", null);
    }

    public record EmailRequest(@NotBlank @Email @Size(max = 320) String email) {
        public EmailRequest { if (email != null) { email = email.trim(); } }
    }
    public record VerifyEmailRequest(@NotBlank @Email @Size(max = 320) String email,
                                     @NotBlank @Pattern(regexp = "\\d{6}") String code) { }
    public record ResetPasswordRequest(@NotBlank @Size(max = 100) String token,
                                        @NotBlank @Size(min = 8, max = 72) String newPassword) { }
    public record ChangePasswordRequest(@NotBlank @Size(max = 72) String currentPassword,
                                         @NotBlank @Size(min = 8, max = 72) String newPassword) { }
}

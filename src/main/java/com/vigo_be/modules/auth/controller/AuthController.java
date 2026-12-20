package com.vigo_be.modules.auth.controller;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.dto.LoginRequest;
import com.vigo_be.modules.auth.dto.RegisterRequest;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.modules.auth.security.GoogleOAuthCodeStore;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.service.LocalAuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final LocalAuthService localAuth;
    private final GoogleOAuthCodeStore googleCodes;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> register(@Valid @RequestBody RegisterRequest request) {
        var user = localAuth.register(request.displayName(), request.email(), request.password());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "Đăng ký đã tạo. Vui lòng nhập mã xác minh gửi đến email để hoàn tất đăng ký",
                        AuthResponse.UserInfo.from(user)));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                          @RequestHeader(value = "User-Agent", required = false) String deviceName) {
        return ApiResponse.ok("Đăng nhập thành công", localAuth.login(request.email(), request.password(), deviceName));
    }

    @GetMapping("/me")
    public ApiResponse<AuthResponse.UserInfo> me(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.ok("Thông tin người dùng", AuthResponse.UserInfo.from(principal.user()));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ApiResponse.ok("Đã làm mới token", auth.refresh(request.refreshToken()));
    }

    @PostMapping("/google/exchange")
    public ApiResponse<AuthResponse> exchangeGoogleCode(@Valid @RequestBody GoogleExchangeRequest request) {
        return ApiResponse.ok("Đăng nhập Google thành công", googleCodes.consume(request.code()));
    }

    @GetMapping("/sessions")
    public ApiResponse<List<SessionInfo>> sessions(@AuthenticationPrincipal AuthPrincipal principal,
                                                  @RequestParam(defaultValue = "0") int page) {
        var data = auth.listSessions(principal.user().getId(), page).stream()
                .map(s -> new SessionInfo(s.getId().toHexString(), s.getDeviceName(), s.getCreatedAt(), s.getLastUsedAt(),
                        s.getId().toHexString().equals(principal.sessionId()))).toList();
        return ApiResponse.ok("Các lần đăng nhập (20 bản ghi/trang)", data);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@AuthenticationPrincipal AuthPrincipal principal) {
        auth.logout(principal.user().getId(), principal.sessionId());
        return ApiResponse.ok("Đã đăng xuất thiết bị hiện tại", null);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ApiResponse<Void> logoutDevice(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable String sessionId) {
        auth.logout(principal.user().getId(), sessionId);
        return ApiResponse.ok("Đã đăng xuất thiết bị được chọn", null);
    }

    @PostMapping("/logout-all")
    public ApiResponse<Void> logoutAll(@AuthenticationPrincipal AuthPrincipal principal) {
        auth.logoutAll(principal.user().getId());
        return ApiResponse.ok("Đã đăng xuất tất cả thiết bị", null);
    }

    public record RefreshRequest(@NotBlank @Size(max = 512) String refreshToken) { }
    public record GoogleExchangeRequest(@NotBlank @Size(max = 128) String code) { }
    public record SessionInfo(String id, String deviceName, Instant createdAt, Instant lastUsedAt, boolean current) { }
}

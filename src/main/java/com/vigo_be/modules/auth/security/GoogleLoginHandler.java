package com.vigo_be.modules.auth.security;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.service.GoogleUserService;
import com.vigo_be.infrastructure.web.JsonResponseWriter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    private final GoogleUserService googleUsers;
    private final AuthService auth;
    private final JsonResponseWriter json;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                         Authentication authentication) throws IOException, ServletException {
        try {
            // Spring Security đã xác minh chữ ký, issuer, audience, hạn và nonce của ID Token.
            OidcUser google = (OidcUser) authentication.getPrincipal();
            var user = googleUsers.findOrCreate(google.getIssuer().toString(), google.getSubject(),
                    google.getEmail(), google.getFullName(), Boolean.TRUE.equals(google.getEmailVerified()));
            var tokens = auth.login(user, request.getHeader("User-Agent"));
            json.write(response, 200, ApiResponse.ok("Đăng nhập Google thành công", tokens));
        } catch (AuthException ex) {
            json.write(response, ex.getStatus().value(), ApiResponse.error(ex.getCode(), ex.getMessage()));
        } catch (Exception ex) {
            json.write(response, 503, ApiResponse.error("LOGIN_UNAVAILABLE", "Tạm thời không thể hoàn tất đăng nhập"));
        } finally {
            // Từ request tiếp theo, client phải gửi JWT; không giữ đăng nhập OAuth trong HTTP session.
            SecurityContextHolder.clearContext();
        }
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                         AuthenticationException exception) throws IOException {
        SecurityContextHolder.clearContext();
        json.write(response, 401, ApiResponse.error("GOOGLE_LOGIN_FAILED", "Đăng nhập Google không thành công. Hãy bắt đầu lại"));
    }
}

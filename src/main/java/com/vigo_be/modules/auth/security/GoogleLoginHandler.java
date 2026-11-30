package com.vigo_be.modules.auth.security;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.service.GoogleUserService;
import com.vigo_be.infrastructure.web.JsonResponseWriter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    private final GoogleUserService googleUsers;
    private final AuthService auth;
    private final JsonResponseWriter json;
    private final GoogleOAuthCodeStore codeStore;
    private final boolean devTokens;

    public GoogleLoginHandler(GoogleUserService googleUsers, AuthService auth, JsonResponseWriter json,
            GoogleOAuthCodeStore codeStore, @Value("${app.auth.dev-token-response:false}") boolean devTokens) {
        this.googleUsers = googleUsers;
        this.auth = auth;
        this.json = json;
        this.codeStore = codeStore;
        this.devTokens = devTokens;
    }

    private boolean wantsJson(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return devTokens && (accept == null || !accept.contains("text/html"));
    }

    private void redirectWithCode(HttpServletResponse response, String handoffCode) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.sendRedirect(codeStore.callbackUrl(handoffCode));
    }

    private void writeSuccess(HttpServletRequest request, HttpServletResponse response, AuthResponse tokens) throws IOException {
        if (wantsJson(request)) json.write(response, 200, ApiResponse.ok("Đăng nhập Google thành công", tokens));
        else redirectWithCode(response, codeStore.issueSuccess(tokens));
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response,
                            HttpStatus status, String code, String message) throws IOException {
        if (wantsJson(request)) json.write(response, status.value(), ApiResponse.error(code, message));
        else redirectWithCode(response, codeStore.issueError(status, code, message));
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                         Authentication authentication) throws IOException, ServletException {
        try {
            // Spring Security đã xác minh chữ ký, issuer, audience, hạn và nonce của ID Token.
            OidcUser google = (OidcUser) authentication.getPrincipal();
            var user = googleUsers.findOrCreate(google.getIssuer().toString(), google.getSubject(),
                    google.getEmail(), google.getFullName(), Boolean.TRUE.equals(google.getEmailVerified()));
            var tokens = auth.login(user, request.getHeader("User-Agent"));
            writeSuccess(request, response, tokens);
        } catch (AuthException ex) {
            writeError(request, response, ex.getStatus(), ex.getCode(), ex.getMessage());
        } catch (Exception ex) {
            writeError(request, response, HttpStatus.SERVICE_UNAVAILABLE, "LOGIN_UNAVAILABLE", "Tạm thời không thể hoàn tất đăng nhập");
        } finally {
            // Từ request tiếp theo, client phải gửi JWT; không giữ đăng nhập OAuth trong HTTP session.
            SecurityContextHolder.clearContext();
        }
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                         AuthenticationException exception) throws IOException {
        SecurityContextHolder.clearContext();
        writeError(request, response, HttpStatus.UNAUTHORIZED, "GOOGLE_LOGIN_FAILED", "Đăng nhập Google không thành công. Hãy bắt đầu lại");
    }
}

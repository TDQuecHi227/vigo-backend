package com.vigo_be.infrastructure.security;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.infrastructure.web.JsonResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final AuthService auth;
    private final JsonResponseWriter json;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/")
                || path.equals("/auth/refresh") || path.equals("/auth/register") || path.equals("/auth/login")
                || path.equals("/auth/verify-email") || path.equals("/auth/resend-verification")
                || path.equals("/auth/forgot-password") || path.equals("/auth/reset-password");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null) { chain.doFilter(request, response); return; }
        try {
            if (!header.regionMatches(true, 0, "Bearer ", 0, 7) || header.length() > 4096) {
                throw AuthException.unauthorized();
            }
            AuthPrincipal principal = auth.authenticate(header.substring(7));
            var authentication = new UsernamePasswordAuthenticationToken(principal, null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + principal.user().getSystemRole())));
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (AuthException ex) {
            SecurityContextHolder.clearContext();
            json.write(response, ex.getStatus().value(), ApiResponse.error(ex.getCode(), ex.getMessage()));
            return;
        } catch (DataAccessException ex) {
            json.write(response, 503, ApiResponse.error("AUTH_UNAVAILABLE", "Tạm thời không thể kiểm tra đăng nhập"));
            return;
        }
        chain.doFilter(request, response);
    }
}

package com.vigo_be.modules.auth.security;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class GoogleOAuthCodeStore {
    private static final Duration CODE_TTL = Duration.ofMinutes(2);
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final String frontendOrigin;

    public GoogleOAuthCodeStore(
            @Value("${app.auth.google.frontend-origin:}") String frontendOrigin,
            @Value("${app.auth.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        this.frontendOrigin = requireOrigin(frontendOrigin.isBlank() ? allowedOrigins.split(",")[0].trim() : frontendOrigin);
        boolean trusted = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).anyMatch(this.frontendOrigin::equals);
        if (!trusted) throw new IllegalArgumentException("Google frontend origin must be in app.auth.allowed-origins");
    }

    private static String requireOrigin(String value) {
        URI uri = URI.create(value);
        if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty())) {
            throw new IllegalArgumentException("Google frontend origin must be an absolute HTTP(S) origin without a path");
        }
        return uri.toASCIIString();
    }

    public String issueSuccess(AuthResponse tokens) {
        return store(new Entry(tokens, null, null, null, Instant.now().plus(CODE_TTL)));
    }

    public String issueError(HttpStatus status, String code, String message) {
        return store(new Entry(null, status, code, message, Instant.now().plus(CODE_TTL)));
    }

    public String callbackUrl(String handoffCode) {
        return frontendOrigin + "/auth/google/callback?code=" + URLEncoder.encode(handoffCode, StandardCharsets.UTF_8);
    }

    public AuthResponse consume(String handoffCode) {
        evictExpired();
        Entry entry = entries.remove(handoffCode);
        if (entry == null || Instant.now().isAfter(entry.expiresAt())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "GOOGLE_CODE_INVALID",
                    "Phiên đăng nhập Google đã hết hạn hoặc không hợp lệ. Vui lòng thử lại.");
        }
        if (entry.tokens() != null) return entry.tokens();
        throw new AuthException(entry.errorStatus(), entry.errorCode(), entry.errorMessage());
    }

    private String store(Entry entry) {
        evictExpired();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        entries.put(code, entry);
        return code;
    }

    private void evictExpired() {
        Instant now = Instant.now();
        entries.entrySet().removeIf(item -> now.isAfter(item.getValue().expiresAt()));
    }

    private record Entry(AuthResponse tokens, HttpStatus errorStatus, String errorCode, String errorMessage, Instant expiresAt) { }
}

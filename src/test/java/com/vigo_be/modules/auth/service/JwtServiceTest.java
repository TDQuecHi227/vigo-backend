package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    private static final String SECRET = "vigo-test-secret-key-with-at-least-thirty-two-bytes";
    private static final Instant CREATED_AT = Instant.parse("2026-12-12T00:00:00Z");

    @Test
    void validTokenReturnsUserAndSessionIdentity() {
        JwtService service = serviceAt(CREATED_AT);
        String token = service.createAccessToken("user-123", "session-456");

        JwtService.AccessIdentity identity = service.verifyAccessToken(token);

        assertEquals("user-123", identity.userId());
        assertEquals("session-456", identity.sessionId());
    }

    @Test
    void expiredTokenIsRejected() {
        String token = serviceAt(CREATED_AT).createAccessToken("user-123", "session-456");
        JwtService verifier = serviceAt(CREATED_AT.plusSeconds(2));

        assertThrows(AuthException.class, () -> verifier.verifyAccessToken(token));
    }

    @Test
    void tokenWithModifiedSignatureIsRejected() {
        String token = serviceAt(CREATED_AT).createAccessToken("user-123", "session-456");
        String[] parts = token.split("\\.");
        int lastIndex = parts[2].length() - 1;
        char replacement = parts[2].charAt(lastIndex) == 'A' ? 'B' : 'A';
        parts[2] = parts[2].substring(0, lastIndex) + replacement;
        String modifiedToken = String.join(".", parts);

        assertThrows(AuthException.class, () -> serviceAt(CREATED_AT).verifyAccessToken(modifiedToken));
    }

    private JwtService serviceAt(Instant instant) {
        return new JwtService(SECRET, 1_000, Clock.fixed(instant, ZoneOffset.UTC));
    }
}

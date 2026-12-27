package com.vigo_be.modules.auth.security;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GoogleOAuthCodeStoreTest {

    @Test
    void issuesAndConsumesSuccessCodeOnce() {
        GoogleOAuthCodeStore store = new GoogleOAuthCodeStore("", "http://localhost:5173");
        AuthResponse tokens = new AuthResponse("access", "refresh", "Bearer", 300, "session", null);
        String code = store.issueSuccess(tokens);

        assertSame(tokens, store.consume(code));
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(AuthException.class, () -> store.consume(code)).getStatus());
    }

    @Test
    void returnsStoredErrorAsAuthenticationException() {
        GoogleOAuthCodeStore store = new GoogleOAuthCodeStore("", "http://localhost:5173");
        String code = store.issueError(HttpStatus.FORBIDDEN, "GOOGLE_BLOCKED", "Login blocked");

        AuthException exception = assertThrows(AuthException.class, () -> store.consume(code));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("GOOGLE_BLOCKED", exception.getCode());
    }

    @Test
    void buildsCallbackUrlAndRejectsUntrustedOrInvalidOrigins() {
        GoogleOAuthCodeStore store = new GoogleOAuthCodeStore("", "http://localhost:5173,https://vigo.test");

        assertEquals("http://localhost:5173/auth/google/callback?code=abc+123", store.callbackUrl("abc 123"));
        assertThrows(IllegalArgumentException.class,
                () -> new GoogleOAuthCodeStore("https://other.test", "http://localhost:5173"));
        assertThrows(IllegalArgumentException.class,
                () -> new GoogleOAuthCodeStore("http://localhost:5173/path", "http://localhost:5173/path"));
    }
}

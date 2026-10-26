package com.vigo_be.infrastructure.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class OAuthCookieRepositoryTest {
    private final String secret = UUID.randomUUID().toString() + UUID.randomUUID();
    private final Clock now = Clock.fixed(Instant.parse("2026-10-25T00:00:00Z"), ZoneOffset.UTC);
    private final OAuthCookieRepository repository = new OAuthCookieRepository(secret, false, new JsonMapper(), now);

    @Test
    void roundTripKeepsStateNonceAndPkceWithoutAnHttpSession() {
        var request = new MockHttpServletRequest();
        request.setContextPath("/api");
        var response = new MockHttpServletResponse();
        var original = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("test-client").redirectUri("http://localhost:8083/api/login/oauth2/code/google")
                .scopes(Set.of("openid", "email", "profile")).state("test-state")
                .attributes(Map.of("registration_id", "google", "nonce", "private-nonce", "code_verifier", "private-verifier"))
                .additionalParameters(Map.of("nonce", "hashed-nonce", "code_challenge", "challenge", "code_challenge_method", "S256"))
                .build();
        repository.saveAuthorizationRequest(original, request, response);
        Cookie cookie = response.getCookie("vigo_oauth");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).doesNotContain("private-nonce", "private-verifier");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        request.setCookies(cookie);
        request.setParameter("state", "test-state");
        var restored = repository.removeAuthorizationRequest(request, response);
        assertThat(restored.getAttributes()).isEqualTo(original.getAttributes());
        assertThat(restored.getAdditionalParameters()).isEqualTo(original.getAdditionalParameters());
        assertThat(restored.getScopes()).isEqualTo(original.getScopes());
        assertThat(restored.getRedirectUri()).isEqualTo(original.getRedirectUri());
        assertThat(restored.getState()).isEqualTo(original.getState());
        assertThat(response.getHeaders("Set-Cookie")).anyMatch(header -> header.contains("Max-Age=0"));
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void tamperedCookieMissingStateAndExpiredCookieAreRejected() {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        repository.saveAuthorizationRequest(OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").clientId("test")
                .state("correct-state").build(), request, response);
        Cookie cookie = response.getCookie("vigo_oauth");
        assertThat(cookie).isNotNull();
        request.setCookies(cookie);
        assertThat(repository.loadAuthorizationRequest(request)).isNull();
        request.setParameter("state", "wrong-state");
        assertThat(repository.loadAuthorizationRequest(request)).isNull();
        request.setParameter("state", "correct-state");
        var later = new OAuthCookieRepository(secret, false, new JsonMapper(), Clock.offset(now, Duration.ofMinutes(6)));
        assertThat(later.loadAuthorizationRequest(request)).isNull();
        request.setCookies(new Cookie("vigo_oauth", "AAAA" + cookie.getValue().substring(4)));
        assertThat(repository.loadAuthorizationRequest(request)).isNull();
    }
}

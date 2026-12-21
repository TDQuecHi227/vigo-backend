package com.vigo_be.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Cookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

public class OAuthCookieRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String COOKIE_NAME = "vigo_oauth";
    private static final int MAX_AGE_SECONDS = 300;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final SecretKeySpec key;
    private final boolean secure;
    private final ObjectMapper mapper;
    private final Clock clock;
    public OAuthCookieRepository(String secret, boolean secure, ObjectMapper mapper) {
        this(secret, secure, mapper, Clock.systemUTC());
    }

    OAuthCookieRepository(String secret, boolean secure, ObjectMapper mapper, Clock clock) {
        try {
            // Khóa riêng cho cookie, không dùng trực tiếp khóa ký JWT làm khóa AES.
            key = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                    .digest(("vigo-oauth-cookie:" + secret).getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
        this.secure = secure;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        if (request.getCookies() == null || request.getParameter("state") == null) { return null; }
        for (Cookie cookie : request.getCookies()) {
            if (!COOKIE_NAME.equals(cookie.getName())) { continue; }
            try {
                if (cookie.getValue().length() > 3800) { return null; }
                byte[] encrypted = Base64.getUrlDecoder().decode(cookie.getValue());
                if (encrypted.length < 29) { return null; }
                ByteBuffer buffer = ByteBuffer.wrap(encrypted);
                byte[] iv = new byte[12];
                buffer.get(iv);
                byte[] ciphertext = new byte[buffer.remaining()];
                buffer.get(ciphertext);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
                StoredRequest stored = mapper.readValue(cipher.doFinal(ciphertext), StoredRequest.class);
                long age = clock.instant().getEpochSecond() - stored.createdAt();
                if (age < 0 || age >= MAX_AGE_SECONDS || stored.state() == null
                        || !MessageDigest.isEqual(stored.state().getBytes(StandardCharsets.UTF_8),
                        request.getParameter("state").getBytes(StandardCharsets.UTF_8))) { return null; }
                return OAuth2AuthorizationRequest.authorizationCode()
                        .authorizationUri(stored.authorizationUri()).clientId(stored.clientId())
                        .redirectUri(stored.redirectUri()).scopes(stored.scopes()).state(stored.state())
                        .additionalParameters(stored.parameters()).attributes(stored.attributes()).build();
            } catch (Exception ex) {
                // Cookie từ trình duyệt là input không tin cậy. Không log nội dung cookie.
                return null;
            }
        }
        return null;
    }
    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest value, HttpServletRequest request,
                                         HttpServletResponse response) {
        if (value == null) { clear(request, response); return; }
        try {
            StoredRequest stored = new StoredRequest(value.getAuthorizationUri(), value.getClientId(),
                    value.getRedirectUri(), value.getScopes(), value.getState(), value.getAdditionalParameters(),
                    value.getAttributes(), clock.instant().getEpochSecond());
            byte[] iv = new byte[12];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(mapper.writeValueAsBytes(stored));
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
            if (encoded.length() > 3800) { throw new IllegalStateException("OAuth cookie exceeds size limit"); }
            response.addCookie(cookie(request, encoded, MAX_AGE_SECONDS));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not prepare Google login", ex);
        }
    }
    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                HttpServletResponse response) {
        OAuth2AuthorizationRequest value = loadAuthorizationRequest(request);
        clear(request, response);
        return value;
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        response.addCookie(cookie(request, "", 0));
    }

    private Cookie cookie(HttpServletRequest request, String value, int maxAge) {
        Cookie cookie = new Cookie(COOKIE_NAME, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(secure || request.isSecure());
        cookie.setPath(request.getContextPath().isEmpty() ? "/" : request.getContextPath());
        cookie.setAttribute("SameSite", "Lax");
        cookie.setMaxAge(maxAge);
        return cookie;
    }

    // Chỉ đọc JSON có schema cụ thể; không deserialize Java object hoặc kiểu tùy ý từ cookie.
    public record StoredRequest(String authorizationUri, String clientId, String redirectUri,
                                Set<String> scopes, String state, Map<String, Object> parameters,
                                Map<String, Object> attributes, long createdAt) { }
}

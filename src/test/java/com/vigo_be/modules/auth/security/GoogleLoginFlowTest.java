package com.vigo_be.modules.auth.security;

import org.bson.types.ObjectId;

import com.sun.net.httpserver.HttpServer;
import com.vigo_be.modules.auth.AuthWebTestSupport;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.user.model.User;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Google giả lập ở localhost: kiểm tra toàn bộ redirect -> state/nonce/PKCE -> JWT của Vigo.
// Test không đăng nhập tài khoản Google thật và không kết nối MongoDB thật.
class GoogleLoginFlowTest extends AuthWebTestSupport {
    private static final JsonMapper JSON = new JsonMapper();
    private static final KeyPair KEYS = keyPair();
    private static final AtomicReference<String> NONCE = new AtomicReference<>();
    private static final AtomicReference<String> CHALLENGE = new AtomicReference<>();
    private static final AtomicReference<String> BAD_CLAIM = new AtomicReference<>("");
    private static final HttpServer GOOGLE = googleServer();
    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void googleEndpoints(DynamicPropertyRegistry properties) {
        String base = "http://localhost:" + GOOGLE.getAddress().getPort();
        properties.add("spring.security.oauth2.client.provider.google.token-uri", () -> base + "/token");
        properties.add("spring.security.oauth2.client.provider.google.jwk-set-uri", () -> base + "/jwks");
        properties.add("spring.security.oauth2.client.provider.google.user-info-uri", () -> base + "/userinfo");
    }

    @BeforeEach
    void saveNewUsersAndLogins() {
        BAD_CLAIM.set("");
        when(users.save(any())).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.setId(new ObjectId("010000000000000000000002"));
            when(users.findById(user.getId())).thenReturn(Optional.of(user));
            return user;
        });
        when(sessions.insert(any())).thenAnswer(call -> {
            AuthSession session = call.getArgument(0);
            when(sessions.findActive(session.getId().toHexString())).thenReturn(session);
            return session;
        });
    }

    @AfterAll
    static void stopGoogle() { GOOGLE.stop(0); }

    @Test
    void browserLoginCreatesUserAndTokensThatWorkInTheApiWithoutAnHttpSession() throws Exception {
        var start = startLogin();
        var callback = mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                        .param("state", start.state()).param("code", "single-use-test-code").cookie(start.cookie()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.authProvider").value("GOOGLE"))
                .andExpect(jsonPath("$.data.user.systemRole").value("USER"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist()).andReturn();
        var body = JSON.readTree(callback.getResponse().getContentAsByteArray());
        mvc.perform(get("/api/auth/me").contextPath("/api")
                        .header("Authorization", "Bearer " + body.at("/data/accessToken").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("Google Test User"));
        assertThat(callback.getRequest().getSession(false)).isNull();
        assertThat(callback.getResponse().getCookie("JSESSIONID")).isNull();
        assertThat(callback.getResponse().getHeaders("Set-Cookie")).anyMatch(value -> value.contains("Max-Age=0"));
    }

    @Test
    void incorrectNonceOrAudienceCannotCreateAUser() throws Exception {
        for (String badClaim : List.of("nonce", "audience")) {
            BAD_CLAIM.set(badClaim);
            var start = startLogin();
            mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                            .param("state", start.state()).param("code", "invalid-id-token").cookie(start.cookie()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_FAILED"));
        }
        verify(users, never()).save(any());
        verify(sessions, never()).insert(any());
    }

    @Test
    void browserCallbackHandsUsableTokensToTheConfiguredFrontend() throws Exception {
        var start = startLogin();
        var callback = mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                        .param("state", start.state()).param("code", "browser-code").cookie(start.cookie())
                        .header("Accept", "text/html,application/xhtml+xml"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string("Cache-Control", "no-store")).andReturn();
        var payload = popupPayload(callback.getResponse().getContentAsString());
        assertThat(payload.get("type").asString()).isEqualTo("vigo:auth:google");
        assertThat(payload.at("/response/data/user/authProvider").asString()).isEqualTo("GOOGLE");
        mvc.perform(get("/api/auth/me").contextPath("/api")
                        .header("Authorization", "Bearer " + payload.at("/response/data/accessToken").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("Google Test User"));
        assertThat(callback.getResponse().getHeader("Location")).isNull();
        assertThat(callback.getRequest().getSession(false)).isNull();
    }

    @Test
    void browserCallbackDoesNotSilentlyLinkAnExistingEmailAccount() throws Exception {
        when(users.findByEmail("google-user@example.test")).thenReturn(Optional.of(User.builder()
                .id(new ObjectId()).email("google-user@example.test").authProvider(User.AuthProvider.LOCAL)
                .status(User.UserStatus.ACTIVE).build()));
        var start = startLogin();
        var callback = mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                        .param("state", start.state()).param("code", "browser-code").cookie(start.cookie())
                        .header("Accept", "text/html"))
                .andExpect(status().isConflict()).andReturn();
        assertThat(popupPayload(callback.getResponse().getContentAsString()).at("/response/code").asString())
                .isEqualTo("ACCOUNT_LINK_REQUIRED");
        verify(users, never()).save(any());
        verify(sessions, never()).insert(any());
    }

    @Test
    void returningGoogleUsersSignInWithoutCreatingAnotherAccount() throws Exception {
        User existing = User.builder().id(new ObjectId()).displayName("Returning User")
                .email("google-user@example.test").authProvider(User.AuthProvider.GOOGLE)
                .status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
        when(users.findByGoogleIssuerAndGoogleSubject("https://accounts.google.com", "google-subject-1"))
                .thenReturn(Optional.of(existing));
        var start = startLogin();
        var callback = mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                        .param("state", start.state()).param("code", "browser-code").cookie(start.cookie())
                        .header("Accept", "text/html"))
                .andExpect(status().isOk()).andReturn();
        assertThat(popupPayload(callback.getResponse().getContentAsString()).at("/response/data/user/id").asString())
                .isEqualTo(existing.getId().toHexString());
        verify(users, never()).save(any());
        verify(sessions).insert(any());
    }

    private static tools.jackson.databind.JsonNode popupPayload(String html) throws Exception {
        var match = java.util.regex.Pattern.compile("id=\"vigo-google-result\" type=\"application/json\">(.*?)</script>",
                java.util.regex.Pattern.DOTALL).matcher(html);
        assertThat(match.find()).isTrue();
        return JSON.readTree(match.group(1));
    }

    private LoginStart startLogin() throws Exception {
        var result = mvc.perform(get("/api/oauth2/authorization/google").contextPath("/api"))
                .andExpect(status().is3xxRedirection()).andReturn();
        var params = UriComponentsBuilder.fromUriString(result.getResponse().getHeader("Location")).build().getQueryParams();
        NONCE.set(URLDecoder.decode(params.getFirst("nonce"), StandardCharsets.UTF_8));
        CHALLENGE.set(URLDecoder.decode(params.getFirst("code_challenge"), StandardCharsets.UTF_8));
        return new LoginStart(URLDecoder.decode(params.getFirst("state"), StandardCharsets.UTF_8),
                result.getResponse().getCookie("vigo_oauth"));
    }

    private static HttpServer googleServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/jwks", exchange -> {
                RSAPublicKey key = (RSAPublicKey) KEYS.getPublic();
                byte[] body = JSON.writeValueAsBytes(Map.of("keys", List.of(Map.of("kty", "RSA", "kid", "test-key", "alg", "RS256",
                        "use", "sig", "n", unsigned(key.getModulus().toByteArray()), "e", unsigned(key.getPublicExponent().toByteArray())))));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.createContext("/token", exchange -> {
                Map<String, String> form = new HashMap<>();
                for (String item : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
                    String[] pair = item.split("=", 2);
                    form.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                }
                byte[] body;
                try {
                    String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256")
                            .digest(form.getOrDefault("code_verifier", "").getBytes(StandardCharsets.US_ASCII)));
                    if (!challenge.equals(CHALLENGE.get())) { throw new IllegalArgumentException("Missing PKCE verifier"); }
                    var token = Jwts.builder().header().keyId("test-key").and().issuer("https://accounts.google.com")
                            .subject("google-subject-1").audience().add("audience".equals(BAD_CLAIM.get()) ? "wrong-client" : "unit-test-client").and()
                            .issuedAt(Date.from(Instant.now())).expiration(Date.from(Instant.now().plusSeconds(300)))
                            .claim("nonce", "nonce".equals(BAD_CLAIM.get()) ? "wrong-nonce" : NONCE.get())
                            .claim("email", "google-user@example.test").claim("email_verified", true).claim("name", "Google Test User")
                            .signWith(KEYS.getPrivate(), Jwts.SIG.RS256).compact();
                    body = JSON.writeValueAsBytes(Map.of("access_token", "fake-google-access", "token_type", "Bearer",
                            "expires_in", 300, "scope", "openid email profile", "id_token", token));
                } catch (Exception ex) {
                    exchange.sendResponseHeaders(400, -1); exchange.close(); return;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.createContext("/userinfo", exchange -> {
                byte[] body = JSON.writeValueAsBytes(Map.of("sub", "google-subject-1", "email", "google-user@example.test",
                        "email_verified", true, "name", "Google Test User"));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.start();
            return server;
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private static KeyPair keyPair() {
        try { var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); return generator.generateKeyPair(); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private static String unsigned(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes);
    }

    private record LoginStart(String state, jakarta.servlet.http.Cookie cookie) { }
}

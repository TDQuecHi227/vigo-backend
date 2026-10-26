package com.vigo_be.modules.auth.controller;

import com.vigo_be.modules.auth.AuthWebTestSupport;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.user.model.User;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LocalAuthApiTest extends AuthWebTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    private final AtomicReference<User> savedUser = new AtomicReference<>();
    private final Map<String, AuthSession> logins = new HashMap<>();
    private final String password = "Vigo-test-password-123";
    private User user;

    @BeforeEach
    void databaseBoundary() {
        user = User.builder().id(new ObjectId()).displayName("An").email("an@example.test")
                .passwordHash(passwords.encode(password)).authProvider(User.AuthProvider.LOCAL)
                .status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(users.save(any())).thenAnswer(call -> {
            User saved = call.getArgument(0);
            saved.setId(new ObjectId());
            savedUser.set(saved);
            return saved;
        });
        when(sessions.insert(any())).thenAnswer(call -> {
            AuthSession login = call.getArgument(0);
            logins.put(login.getId().toHexString(), login);
            return login;
        });
        when(sessions.findActive(anyString())).thenAnswer(call -> logins.get(call.getArgument(0)));
        when(sessions.rotate(anyString(), anyString(), anyString())).thenAnswer(call -> {
            AuthSession login = logins.get(call.getArgument(0));
            if (login == null || !login.getRefreshTokenHash().equals(call.getArgument(1))) { return null; }
            login.setRefreshTokenHash(call.getArgument(2));
            return login;
        });
        when(sessions.revoke(eq(user.getId()), anyString())).thenAnswer(call -> logins.remove(call.getArgument(1)) != null);
    }

    @Test
    void registerIsPublicNormalizesEmailAndNeverReturnsThePasswordOrHash() throws Exception {
        String body = json.writeValueAsString(Map.of("displayName", " An ", "email", " NEW@Example.test ", "password", password));
        var result = mvc.perform(post("/api/auth/register").contextPath("/api")
                        .header("Authorization", "Bearer expired-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.email").value("new@example.test"))
                .andExpect(jsonPath("$.data.authProvider").value("LOCAL"))
                .andExpect(jsonPath("$.data.systemRole").value("USER"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist()).andReturn();
        assertThat(passwords.matches(password, savedUser.get().getPasswordHash())).isTrue();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void localLoginTokensWorkWithMeRefreshAndLogout() throws Exception {
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        String body = json.writeValueAsString(Map.of("email", " AN@Example.test ", "password", password));
        var result = mvc.perform(post("/api/auth/login").contextPath("/api").header("User-Agent", "Postman")
                        .header("Authorization", "Bearer expired-token").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.authProvider").value("LOCAL"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist()).andReturn();
        var tokens = json.readTree(result.getResponse().getContentAsByteArray()).get("data");
        String accessToken = tokens.get("accessToken").asString();
        String refreshToken = tokens.get("refreshToken").asString();
        mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.email").value(user.getEmail()));
        var refreshed = mvc.perform(post("/api/auth/refresh").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk()).andReturn();
        String newRefresh = json.readTree(refreshed.getResponse().getContentAsByteArray()).at("/data/refreshToken").asString();
        assertThat(newRefresh).isNotEqualTo(refreshToken);
        mvc.perform(post("/api/auth/logout").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isUnauthorized());
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void unknownEmailAndWrongPasswordReturnTheSame401() throws Exception {
        String body = json.writeValueAsString(Map.of("email", user.getEmail(), "password", "wrong-password"));
        for (boolean exists : new boolean[]{false, true}) {
            when(users.findByEmail(user.getEmail())).thenReturn(exists ? Optional.of(user) : Optional.empty());
            mvc.perform(post("/api/auth/login").contextPath("/api").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        assertThat(logins).isEmpty();
    }

    @Test
    void googleOnlyAccountCannotBeOverwrittenOrUsedWithAPassword() throws Exception {
        user.setAuthProvider(User.AuthProvider.GOOGLE);
        user.setPasswordHash(null);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        String body = json.writeValueAsString(Map.of("displayName", "An", "email", user.getEmail(), "password", password));
        mvc.perform(post("/api/auth/register").contextPath("/api").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
        mvc.perform(post("/api/auth/login").contextPath("/api").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(savedUser.get()).isNull();
    }

    @Test
    void lockedAccountCannotLoginEvenWithTheCorrectPassword() throws Exception {
        user.setStatus(User.UserStatus.LOCKED);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        mvc.perform(post("/api/auth/login").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", password))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        assertThat(logins).isEmpty();
    }

    @Test
    void invalidRegistrationInputIsRejected() throws Exception {
        for (var input : new Object[][]{
                {"", "valid@example.test", password}, {"An", "invalid-email", password},
                {"An", "valid@example.test", "short"}, {"An", "valid@example.test", "á".repeat(40)}}) {
            mvc.perform(post("/api/auth/register").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("displayName", input[0], "email", input[1], "password", input[2]))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/auth/login").contextPath("/api").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        assertThat(savedUser.get()).isNull();
    }
}

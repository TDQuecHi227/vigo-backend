package com.vigo_be.modules.auth.controller;

import com.vigo_be.modules.auth.AuthWebTestSupport;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository.Purpose;
import com.vigo_be.modules.user.model.User;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AccountSecurityApiTest extends AuthWebTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired AuthService auth;

    @Test
    void registrationSendsVerificationWithoutExposingTokenAndUnverifiedLoginIsAllowed() throws Exception {
        when(users.save(any())).thenAnswer(call -> { User user = call.getArgument(0); user.setId(new ObjectId()); return user; });
        when(accountSecurity.issue(any(), eq(Purpose.VERIFY_EMAIL), any(), any())).thenReturn(true);
        mvc.perform(post("/api/auth/register").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("displayName", "An", "email", "an@example.test", "password", "Password123!"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.emailVerification").doesNotExist());
        verify(authMail).send(eq("an@example.test"), anyString(), contains("http://localhost:5173/verify-email#token="));
        User user = localUser(); user.setEmailVerifiedAt(null);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        mvc.perform(post("/api/auth/login").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", "Password123!"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.accessToken").isNotEmpty());
    }

    @Test
    void publicEmailRequestsHaveSameResponseForKnownAndUnknownAccountsAndIgnoreExpiredBearer() throws Exception {
        User user = localUser();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        for (String endpoint : new String[]{"forgot-password", "resend-verification"}) {
            String previous = null;
            for (String email : new String[]{"unknown@example.test", user.getEmail()}) {
                var result = mvc.perform(post("/api/auth/" + endpoint).contextPath("/api")
                                .header("Authorization", "Bearer expired-token").contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(Map.of("email", email))))
                        .andExpect(status().isOk()).andReturn();
                if (previous != null) { assertThat(result.getResponse().getContentAsString()).isEqualTo(previous); }
                previous = result.getResponse().getContentAsString();
            }
        }
    }

    @Test
    void invalidLinksAndBodiesAreRejectedAndChangeRequiresLogin() throws Exception {
        for (String endpoint : new String[]{"verify-email", "reset-password"}) {
            mvc.perform(post("/api/auth/" + endpoint).contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("token", "malformed", "newPassword", "NewPassword123!"))))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_TOKEN"));
        }
        for (String endpoint : new String[]{"verify-email", "resend-verification", "forgot-password", "reset-password"}) {
            mvc.perform(post("/api/auth/" + endpoint).contextPath("/api").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/auth/change-password").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\",\"newPassword\":\"NewPassword123!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordInvalidatesCurrentAccessAndRefreshTokens() throws Exception {
        User user = localUser();
        user.setEmailVerifiedAt(null);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        var tokens = auth.login(user, "Phone");
        when(sessions.findActive(tokens.sessionId())).thenReturn(AuthSession.builder().userId(user.getId()).credentialsVersion(0).build());
        when(accountSecurity.changePassword(eq(user), anyString(), any())).thenAnswer(call -> {
            user.setPasswordHash(call.getArgument(1)); user.setCredentialsVersion(1); return user;
        });
        mvc.perform(post("/api/auth/change-password").contextPath("/api").header("Authorization", "Bearer " + tokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("currentPassword", "Password123!", "newPassword", "NewPassword123!"))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", tokens.refreshToken()))))
                .andExpect(status().isUnauthorized());
        verify(sessions).revokeAll(user.getId());
    }

    private User localUser() {
        return User.builder().id(new ObjectId()).email("an@example.test").displayName("An")
                .passwordHash(passwords.encode("Password123!")).emailVerifiedAt(Instant.now())
                .authProvider(User.AuthProvider.LOCAL).status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
    }
}

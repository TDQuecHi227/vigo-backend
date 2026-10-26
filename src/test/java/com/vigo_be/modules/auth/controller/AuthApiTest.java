package com.vigo_be.modules.auth.controller;

import org.bson.types.ObjectId;

import com.vigo_be.modules.auth.AuthWebTestSupport;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.auth.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthApiTest extends AuthWebTestSupport {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    private User user;
    private String accessToken;

    @BeforeEach
    void activeLogin() {
        user = User.builder().id(new ObjectId("010000000000000000000001")).email("user@example.test").displayName("An")
                .status(User.UserStatus.ACTIVE).authProvider(User.AuthProvider.GOOGLE).systemRole(User.SystemRole.USER).passwordHash("not-for-response").build();
        when(users.findById(new ObjectId("010000000000000000000001"))).thenReturn(Optional.of(user));
        when(sessions.findActive("020000000000000000000001")).thenReturn(AuthSession.builder().id(new ObjectId("020000000000000000000001")).userId(new ObjectId("010000000000000000000001")).build());
        accessToken = jwt.createAccessToken("010000000000000000000001", "020000000000000000000001");
    }

    @Test
    void meWithoutJwtReturnsJson401AndDoesNotCreateHttpSession() throws Exception {
        var result = mvc.perform(get("/api/auth/me").contextPath("/api"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED")).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void validJwtReturnsOnlyPublicUserFields() throws Exception {
        var result = mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("An"))
                .andExpect(jsonPath("$.data.systemRole").value("USER"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(header().string("Cache-Control", containsString("no-store"))).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void revokedLoginAndDisabledUserCannotUseAnOtherwiseValidJwt() throws Exception {
        when(sessions.findActive("020000000000000000000001")).thenReturn(null);
        mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
        when(sessions.findActive("020000000000000000000001")).thenReturn(AuthSession.builder().id(new ObjectId("020000000000000000000001")).userId(new ObjectId("010000000000000000000001")).build());
        user.setStatus(User.UserStatus.LOCKED);
        mvc.perform(get("/api/auth/me").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void logoutAndLogoutAllAreProtected() throws Exception {
        mvc.perform(post("/api/auth/logout").contextPath("/api")).andExpect(status().isUnauthorized());
        when(sessions.revoke(new ObjectId("010000000000000000000001"), "020000000000000000000001")).thenReturn(true);
        mvc.perform(post("/api/auth/logout").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout-all").contextPath("/api").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    @Test
    void invalidRefreshBodyReturns400AndInvalidRefreshTokenReturns401() throws Exception {
        mvc.perform(post("/api/auth/refresh").contextPath("/api").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/refresh").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"invalid\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userCannotDeleteAnotherUsersLogin() throws Exception {
        mvc.perform(delete("/api/auth/sessions/another-login").contextPath("/api")
                .header("Authorization", "Bearer " + accessToken)).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheConfiguredFrontendOriginIsAllowed() throws Exception {
        mvc.perform(options("/api/auth/me").contextPath("/api").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/api/auth/me").contextPath("/api").header("Origin", "https://untrusted.example.test")
                .header("Access-Control-Request-Method", "GET")).andExpect(status().isForbidden());
    }

    @Test
    void googleStartUsesTheCorrectCallbackPkceAndCookieInsteadOfHttpSession() throws Exception {
        var result = mvc.perform(get("/api/oauth2/authorization/google").contextPath("/api")
                .with(request -> { request.setServerPort(8083); return request; }))
                .andExpect(status().is3xxRedirection()).andReturn();
        String location = result.getResponse().getHeader("Location");
        assertThat(location).startsWith("https://accounts.google.com/").contains("state=", "nonce=", "code_challenge=", "code_challenge_method=S256")
                .contains("redirect_uri=http://localhost:8083/api/login/oauth2/code/google");
        assertThat(result.getResponse().getCookie("vigo_oauth")).isNotNull();
        assertThat(result.getResponse().getCookie("JSESSIONID")).isNull();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void callbackWithoutItsStateCookieFailsWithoutCreatingAUser() throws Exception {
        mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api").param("code", "fake-code").param("state", "fake-state"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_FAILED"));
        verify(users, never()).save(any());
    }
}

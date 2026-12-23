package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String SESSION_ID = "64b000000000000000000001";
    private static final String USER_ID = "64b000000000000000000002";
    private static final String REFRESH_TOKEN = SESSION_ID + ".AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Mock
    private UserRepository users;
    @Mock
    private AuthSessionRepository sessions;
    @Mock
    private JwtService jwt;
    @InjectMocks
    private AuthService auth;

    @Test
    void loginCreatesSessionWithHashedRefreshTokenAndShortDeviceName() {
        User user = activeUser();
        when(jwt.createAccessToken(eq(USER_ID), anyString())).thenReturn("access-token");
        when(jwt.expiresInSeconds()).thenReturn(900L);

        String longDeviceName = "D".repeat(240);
        AuthResponse response = auth.login(user, longDeviceName);

        ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessions).insert(sessionCaptor.capture());
        AuthSession saved = sessionCaptor.getValue();
        assertEquals(24, saved.getId().toHexString().length());
        assertEquals(USER_ID, saved.getUserId().toHexString());
        assertEquals(64, saved.getRefreshTokenHash().length());
        assertNotEquals(response.refreshToken(), saved.getRefreshTokenHash());
        assertEquals(200, saved.getDeviceName().length());
        assertEquals(saved.getId().toHexString(), response.sessionId());
        assertEquals("access-token", response.accessToken());
        assertEquals(900L, response.expiresIn());
    }

    @Test
    void loginRejectsDisabledUserWithoutCreatingSession() {
        User user = activeUser();
        user.setStatus(User.UserStatus.LOCKED);

        AuthException exception = assertThrows(AuthException.class, () -> auth.login(user, "Browser"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        verify(sessions, never()).insert(any(AuthSession.class));
    }

    @Test
    void refreshRejectsMalformedTokenBeforeRepositoryLookup() {
        AuthException exception = assertThrows(AuthException.class, () -> auth.refresh("malformed"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        verify(sessions, never()).findActive(anyString());
    }

    @Test
    void refreshRotatesTokenOnlyForCurrentSessionHash() {
        User user = activeUser();
        AuthSession session = activeSession(user);
        when(sessions.findActive(SESSION_ID)).thenReturn(session);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(jwt.createAccessToken(eq(USER_ID), eq(SESSION_ID))).thenReturn("new-access-token");
        when(jwt.expiresInSeconds()).thenReturn(900L);
        when(sessions.rotate(eq(SESSION_ID), eq(hash(REFRESH_TOKEN)), anyString())).thenReturn(session);

        AuthResponse result = auth.refresh(REFRESH_TOKEN);

        ArgumentCaptor<String> replacementHash = ArgumentCaptor.forClass(String.class);
        verify(sessions).rotate(eq(SESSION_ID), eq(hash(REFRESH_TOKEN)), replacementHash.capture());
        assertEquals(64, replacementHash.getValue().length());
        assertNotEquals(hash(REFRESH_TOKEN), replacementHash.getValue());
        assertEquals("new-access-token", result.accessToken());
        assertEquals(SESSION_ID, result.sessionId());
    }

    @Test
    void refreshRejectsSessionCreatedWithOlderCredentialVersion() {
        User user = activeUser();
        user.setCredentialsVersion(3);
        AuthSession session = activeSession(user);
        session.setCredentialsVersion(2);
        when(sessions.findActive(SESSION_ID)).thenReturn(session);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class, () -> auth.refresh(REFRESH_TOKEN));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        verify(sessions, never()).rotate(anyString(), anyString(), anyString());
    }

    @Test
    void refreshRejectsTokenAlreadyRotatedByAnotherRequest() {
        User user = activeUser();
        when(sessions.findActive(SESSION_ID)).thenReturn(activeSession(user));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(jwt.createAccessToken(eq(USER_ID), eq(SESSION_ID))).thenReturn("access-token");
        when(jwt.expiresInSeconds()).thenReturn(900L);
        when(sessions.rotate(eq(SESSION_ID), eq(hash(REFRESH_TOKEN)), anyString())).thenReturn(null);

        AuthException exception = assertThrows(AuthException.class, () -> auth.refresh(REFRESH_TOKEN));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
    }

    @Test
    void authenticateRequiresJwtUserToMatchSessionOwner() {
        User sessionOwner = activeUser();
        AuthSession session = activeSession(sessionOwner);
        when(jwt.verifyAccessToken("valid-token"))
                .thenReturn(new JwtService.AccessIdentity("64b000000000000000000099", SESSION_ID));
        when(sessions.findActive(SESSION_ID)).thenReturn(session);

        AuthException exception = assertThrows(AuthException.class, () -> auth.authenticate("valid-token"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        verify(users, never()).findById(any(ObjectId.class));
    }

    @Test
    void authenticateRejectsSessionWithStaleCredentialVersion() {
        User user = activeUser();
        user.setCredentialsVersion(4);
        AuthSession session = activeSession(user);
        session.setCredentialsVersion(3);
        when(jwt.verifyAccessToken("valid-token")).thenReturn(new JwtService.AccessIdentity(USER_ID, SESSION_ID));
        when(sessions.findActive(SESSION_ID)).thenReturn(session);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class, () -> auth.authenticate("valid-token"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
    }

    @Test
    void logoutFailsWhenSessionWasNotActiveAndLogoutAllRevokesEverySession() {
        ObjectId userId = new ObjectId(USER_ID);
        when(sessions.revoke(userId, "not-an-object-id")).thenReturn(false);

        AuthException exception = assertThrows(AuthException.class,
                () -> auth.logout(userId, "not-an-object-id"));
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());

        auth.logoutAll(userId);

        verify(sessions).revokeAll(userId);
    }

    @Test
    void listSessionsRejectsOutOfRangePageAndReturnsRequestedPage() {
        ObjectId userId = new ObjectId(USER_ID);
        AuthException exception = assertThrows(AuthException.class, () -> auth.listSessions(userId, -1));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        List<AuthSession> expected = List.of(activeSession(activeUser()));
        when(sessions.listActive(userId, 2)).thenReturn(expected);

        assertSame(expected, auth.listSessions(userId, 2));
    }

    private User activeUser() {
        User user = new User();
        user.setId(new ObjectId(USER_ID));
        user.setDisplayName("Test User");
        user.setEmail("person@example.test");
        user.setAuthProvider(User.AuthProvider.LOCAL);
        user.setStatus(User.UserStatus.ACTIVE);
        user.setSystemRole(User.SystemRole.USER);
        user.setCredentialsVersion(1);
        return user;
    }

    private AuthSession activeSession(User user) {
        return AuthSession.builder()
                .id(new ObjectId(SESSION_ID))
                .userId(user.getId())
                .refreshTokenHash(hash(REFRESH_TOKEN))
                .credentialsVersion(user.getCredentialsVersion())
                .build();
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}

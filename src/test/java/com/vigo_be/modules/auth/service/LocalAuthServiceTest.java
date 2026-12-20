package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalAuthServiceTest {

    private static final String PASSWORD = "ViGoPassword123!";

    @Mock
    private UserRepository users;
    @Mock
    private PasswordEncoder passwords;
    @Mock
    private AuthService auth;
    @Mock
    private AccountSecurityService accountSecurity;

    private LocalAuthService localAuth;

    @BeforeEach
    void setUp() {
        when(passwords.encode(anyString())).thenReturn("encoded-password");
        localAuth = new LocalAuthService(users, passwords, auth, accountSecurity);
    }

    @Test
    void registerNormalizesEmailSetsOrdinaryUserRoleAndSendsVerification() {
        when(users.findByEmail("new@example.test")).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = localAuth.register("  Test User  ", " New@Example.Test ", PASSWORD);

        assertEquals("Test User", registered.getDisplayName());
        assertEquals("new@example.test", registered.getEmail());
        assertEquals("encoded-password", registered.getPasswordHash());
        assertEquals(User.AuthProvider.LOCAL, registered.getAuthProvider());
        assertEquals(User.UserStatus.PENDING_VERIFICATION, registered.getStatus());
        assertNull(registered.getEmailVerifiedAt());
        assertEquals(User.SystemRole.USER, registered.getSystemRole());
        verify(accountSecurity).requireMailConfigured();
        verify(accountSecurity).sendRegistrationVerification(registered);
    }

    @Test
    void registerRejectsExistingEmailBeforeSavingOrSendingMail() {
        when(users.findByEmail("existing@example.test")).thenReturn(Optional.of(activeLocalUser()));

        AuthException exception = assertThrows(AuthException.class,
                () -> localAuth.register("Test", "Existing@Example.Test", PASSWORD));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(users, never()).save(any(User.class));
        verify(accountSecurity, never()).sendRegistrationVerification(any(User.class));
    }

    @Test
    void registerConvertsConcurrentUniqueIndexConflictToEmailConflict() {
        when(users.findByEmail("new@example.test")).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenThrow(new DuplicateKeyException("duplicate email"));

        AuthException exception = assertThrows(AuthException.class,
                () -> localAuth.register("Test", "new@example.test", PASSWORD));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(accountSecurity, never()).sendRegistrationVerification(any(User.class));
    }

    @Test
    void loginNormalizesEmailAndDelegatesValidCredentials() {
        User user = activeLocalUser();
        when(users.findByEmail("person@example.test")).thenReturn(Optional.of(user));
        when(passwords.matches(PASSWORD, user.getPasswordHash())).thenReturn(true);
        AuthResponse expected = new AuthResponse("access", "refresh", "Bearer", 900, "session",
                AuthResponse.UserInfo.from(user));
        when(auth.login(user, "Laptop")).thenReturn(expected);

        AuthResponse response = localAuth.login(" Person@Example.Test ", PASSWORD, "Laptop");

        assertSame(expected, response);
        verify(auth).login(user, "Laptop");
    }

    @Test
    void loginRejectsAccountBeforeEmailVerificationWithoutCreatingSession() {
        User user = pendingLocalUser();
        when(users.findByEmail("person@example.test")).thenReturn(Optional.of(user));
        when(passwords.matches(PASSWORD, user.getPasswordHash())).thenReturn(true);

        AuthException exception = assertThrows(AuthException.class,
                () -> localAuth.login("person@example.test", PASSWORD, "Laptop"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("EMAIL_NOT_VERIFIED", exception.getCode());
        verify(auth, never()).login(any(User.class), anyString());
    }

    @Test
    void loginRejectsIncorrectPasswordWithoutCreatingSession() {
        User user = activeLocalUser();
        when(users.findByEmail("person@example.test")).thenReturn(Optional.of(user));
        when(passwords.matches("wrong-password", user.getPasswordHash())).thenReturn(false);

        AuthException exception = assertThrows(AuthException.class,
                () -> localAuth.login("person@example.test", "wrong-password", "Browser"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        verify(auth, never()).login(any(User.class), anyString());
    }

    @Test
    void loginUsesDummyHashForUnknownEmailAndRejectsGoogleOnlyUser() {
        when(users.findByEmail("missing@example.test")).thenReturn(Optional.empty());
        when(passwords.matches(PASSWORD, "encoded-password")).thenReturn(false);

        assertThrows(AuthException.class,
                () -> localAuth.login("missing@example.test", PASSWORD, "Browser"));
        verify(passwords).matches(PASSWORD, "encoded-password");

        User googleUser = activeLocalUser();
        googleUser.setAuthProvider(User.AuthProvider.GOOGLE);
        when(users.findByEmail("google@example.test")).thenReturn(Optional.of(googleUser));

        assertThrows(AuthException.class,
                () -> localAuth.login("google@example.test", PASSWORD, "Browser"));
        verify(auth, never()).login(any(User.class), anyString());
    }

    private User activeLocalUser() {
        User user = new User();
        user.setId(new ObjectId("64b000000000000000000001"));
        user.setDisplayName("Test User");
        user.setEmail("person@example.test");
        user.setPasswordHash("stored-hash");
        user.setAuthProvider(User.AuthProvider.LOCAL);
        user.setStatus(User.UserStatus.ACTIVE);
        user.setEmailVerifiedAt(Instant.now());
        user.setSystemRole(User.SystemRole.USER);
        return user;
    }

    private User pendingLocalUser() {
        User user = activeLocalUser();
        user.setStatus(User.UserStatus.PENDING_VERIFICATION);
        user.setEmailVerifiedAt(null);
        return user;
    }
}

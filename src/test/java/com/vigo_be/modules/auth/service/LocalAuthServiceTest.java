package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LocalAuthServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final JwtService jwt = new JwtService(UUID.randomUUID().toString() + UUID.randomUUID(), 900_000);
    private final AuthService auth = new AuthService(users, sessions, jwt);
    private final AccountSecurityService accountSecurity = mock(AccountSecurityService.class);
    private final LocalAuthService local = new LocalAuthService(users, passwords, auth, accountSecurity);
    private final String password = "Vigo-test-password-123";

    @BeforeEach
    void saveUsers() {
        when(users.save(any())).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.setId(new ObjectId());
            return user;
        });
    }

    @Test
    void registerStoresOnlyAPasswordHashAndCreatesANormalLocalUser() {
        User user = local.register("  Nguyễn An  ", "  AN@Example.test  ", password);
        assertThat(user).isNotNull();
        assertThat(user.getDisplayName()).isEqualTo("Nguyễn An");
        assertThat(user.getEmail()).isEqualTo("an@example.test");
        assertThat(user.getPasswordHash()).isNotEqualTo(password);
        assertThat(passwords.matches(password, user.getPasswordHash())).isTrue();
        assertThat(user.getAuthProvider()).isEqualTo(User.AuthProvider.LOCAL);
        assertThat(user.getStatus()).isEqualTo(User.UserStatus.ACTIVE);
        assertThat(user.getSystemRole()).isEqualTo(User.SystemRole.USER);
        assertThat(user.getGoogleSubject()).isNull();
        assertThat(user.getEmailVerifiedAt()).isNull();
        verify(accountSecurity).sendRegistrationVerification(user);
        verifyNoInteractions(sessions);
    }

    @Test
    void registerDoesNotOverwriteAnExistingLocalOrGoogleAccount() {
        for (var provider : User.AuthProvider.values()) {
            when(users.findByEmail("an@example.test"))
                    .thenReturn(Optional.of(User.builder().authProvider(provider).build()));
            assertThatThrownBy(() -> local.register("An", "AN@example.test", password))
                    .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(409));
        }
        verify(users, never()).save(any());
    }

    @Test
    void concurrentDuplicateRegistrationReturnsConflict() {
        doThrow(new DuplicateKeyException("duplicate email")).when(users).save(any());
        assertThatThrownBy(() -> local.register("An", "an@example.test", password))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(409));
    }

    @Test
    void loginChecksPasswordAndIssuesTheExistingJwtAndRefreshTokens() {
        User user = localUser();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        var response = local.login(" AN@EXAMPLE.TEST ", password, "Postman");
        assertThat(response).isNotNull();
        assertThat(response.user().id()).isEqualTo(user.getId().toHexString());
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(jwt.verifyAccessToken(response.accessToken()).userId()).isEqualTo(user.getId().toHexString());
    }

    @Test
    void wrongPasswordUnknownEmailAndGoogleOnlyAccountUseTheSameError() {
        assertInvalidLogin();
        when(users.findByEmail("an@example.test")).thenReturn(Optional.of(localUser()));
        assertInvalidLogin();
        when(users.findByEmail("an@example.test")).thenReturn(Optional.of(
                User.builder().authProvider(User.AuthProvider.GOOGLE).status(User.UserStatus.ACTIVE).build()));
        assertInvalidLogin();
        verifyNoInteractions(sessions);
    }

    @Test
    void lockedUserWithCorrectPasswordIsRejected() {
        User user = localUser();
        user.setStatus(User.UserStatus.LOCKED);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        assertThatThrownBy(() -> local.login(user.getEmail(), password, "Postman"))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getCode()).isEqualTo("ACCOUNT_DISABLED"));
        verifyNoInteractions(sessions);
    }

    @Test
    void bcryptByteLimitIsCheckedWithoutTruncatingUnicodePasswords() {
        String tooManyBytes = "á".repeat(40);
        assertThatThrownBy(() -> local.register("An", "an@example.test", tooManyBytes))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(400));
        assertThatThrownBy(() -> local.login("an@example.test", tooManyBytes, "Postman"))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(400));
        verify(users, never()).save(any());
    }

    private void assertInvalidLogin() {
        assertThatThrownBy(() -> local.login("an@example.test", "wrong-password", "Postman"))
                .isInstanceOfSatisfying(AuthException.class, ex -> {
                    assertThat(ex.getStatus().value()).isEqualTo(401);
                    assertThat(ex.getCode()).isEqualTo("INVALID_CREDENTIALS");
                });
    }

    private User localUser() {
        return User.builder().id(new ObjectId()).email("an@example.test").displayName("An")
                .emailVerifiedAt(java.time.Instant.now())
                .passwordHash(passwords.encode(password)).authProvider(User.AuthProvider.LOCAL)
                .status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
    }
}

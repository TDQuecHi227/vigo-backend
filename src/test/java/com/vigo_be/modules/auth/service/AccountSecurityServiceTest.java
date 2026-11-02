package com.vigo_be.modules.auth.service;

import com.vigo_be.infrastructure.integration.mail.AuthMailSender;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository.Purpose;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountSecurityServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final AuthMailSender mail = mock(AuthMailSender.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final User user = User.builder().id(new ObjectId()).email("an@example.test")
            .authProvider(User.AuthProvider.LOCAL).status(User.UserStatus.ACTIVE)
            .systemRole(User.SystemRole.USER).passwordHash(passwords.encode("OldPassword123!")).build();
    private final MemorySecurity storage = new MemorySecurity();
    private final AccountSecurityService service = new AccountSecurityService(users, storage, sessions, passwords, mail,
            "http://localhost:5173/verify-email", "http://localhost:5173/reset-password", 86400, 900, 60);
    private final List<String> delivered = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setup() {
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        doAnswer(call -> { delivered.add(call.getArgument(2)); return null; })
                .when(mail).send(anyString(), anyString(), anyString());
    }

    @Test
    void verificationHashedTokenIsSingleUseAndLoginWorksBeforeAndAfterVerification() {
        var jwt = new JwtService(UUID.randomUUID().toString() + UUID.randomUUID(), 900000);
        var auth = new AuthService(users, sessions, jwt);
        assertThat(auth.login(user, "Phone")).isNotNull();
        service.sendRegistrationVerification(user);
        String token = lastToken();
        assertThat(user.getEmailVerification().hash()).hasSize(64).isNotEqualTo(token);
        assertThat(user.getEmailVerification().expiresAt()).isAfter(Instant.now().plusSeconds(86390));
        assertThat(delivered.getFirst()).contains("http://localhost:5173/verify-email#token=");
        service.verifyEmail(token);
        assertThat(user.getEmailVerifiedAt()).isNotNull();
        assertThat(auth.login(user, "Phone")).isNotNull();
        assertCode(() -> service.verifyEmail(token), "INVALID_OR_EXPIRED_TOKEN");
    }

    @Test
    void expiredAndWrongPurposeAndMalformedTokensCannotBeUsed() {
        service.sendRegistrationVerification(user);
        String verifyToken = lastToken();
        assertCode(() -> service.resetPassword(verifyToken, "NewPassword123!"), "INVALID_OR_EXPIRED_TOKEN");
        user.setEmailVerification(new User.EmailToken(AccountSecurityService.hash(verifyToken), Instant.now().minusSeconds(1), Instant.now()));
        assertCode(() -> service.verifyEmail(verifyToken), "INVALID_OR_EXPIRED_TOKEN");
        service.forgotPassword(user.getEmail());
        String resetToken = lastToken();
        assertCode(() -> service.verifyEmail(resetToken), "INVALID_OR_EXPIRED_TOKEN");
        user.setPasswordReset(new User.EmailToken(AccountSecurityService.hash(resetToken), Instant.now().minusSeconds(1), Instant.now()));
        assertCode(() -> service.resetPassword(resetToken, "NewPassword123!"), "INVALID_OR_EXPIRED_TOKEN");
        assertCode(() -> service.verifyEmail("bad"), "INVALID_OR_EXPIRED_TOKEN");
        verifyNoInteractions(sessions);
    }

    @Test
    void cooldownIsSharedAndResendingReplacesOldToken() {
        service.resendVerification(" AN@EXAMPLE.TEST ");
        String old = lastToken();
        service.resendVerification(user.getEmail());
        assertThat(delivered).hasSize(1);
        User.EmailToken previous = user.getEmailVerification();
        user.setEmailVerification(new User.EmailToken(previous.hash(), previous.expiresAt(), Instant.now().minusSeconds(61)));
        service.resendVerification(user.getEmail());
        assertThat(delivered).hasSize(2);
        assertCode(() -> service.verifyEmail(old), "INVALID_OR_EXPIRED_TOKEN");
        service.verifyEmail(lastToken());
    }

    @Test
    void unknownGoogleAndLockedAccountsDoNotGetResetEmails() {
        service.forgotPassword("unknown@example.test");
        user.setAuthProvider(User.AuthProvider.GOOGLE);
        service.forgotPassword(user.getEmail());
        user.setAuthProvider(User.AuthProvider.LOCAL);
        user.setStatus(User.UserStatus.LOCKED);
        service.forgotPassword(user.getEmail());
        assertThat(delivered).isEmpty();
    }

    @Test
    void resetChangesPasswordOnceAndInvalidatesSessionsWithoutVerifyingEmail() {
        service.forgotPassword(user.getEmail());
        String token = lastToken();
        assertThat(user.getPasswordReset().expiresAt()).isBefore(Instant.now().plusSeconds(901));
        service.resetPassword(token, "NewPassword123!");
        assertThat(passwords.matches("NewPassword123!", user.getPasswordHash())).isTrue();
        assertThat(passwords.matches("OldPassword123!", user.getPasswordHash())).isFalse();
        assertThat(user.getEmailVerifiedAt()).isNull();
        assertThat(user.getCredentialsVersion()).isEqualTo(1);
        verify(sessions).revokeAll(user.getId());
        assertCode(() -> service.resetPassword(token, "AnotherPassword123!"), "INVALID_OR_EXPIRED_TOKEN");
    }

    @Test
    void concurrentResetAllowsOnlyOnePasswordUpdate() {
        service.forgotPassword(user.getEmail());
        String token = lastToken();
        var a = CompletableFuture.supplyAsync(() -> tryReset(token));
        var b = CompletableFuture.supplyAsync(() -> tryReset(token));
        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(true, false);
        assertThat(user.getCredentialsVersion()).isEqualTo(1);
    }

    @Test
    void changeRequiresCurrentPasswordAndDifferentValidNewPassword() {
        assertThat(user.getEmailVerifiedAt()).isNull();
        service.forgotPassword(user.getEmail());
        String oldReset = lastToken();
        assertCode(() -> service.changePassword(user.getId(), "wrong-password", "NewPassword123!"), "INVALID_CREDENTIALS");
        assertCode(() -> service.changePassword(user.getId(), "OldPassword123!", "OldPassword123!"), "PASSWORD_UNCHANGED");
        assertCode(() -> service.changePassword(user.getId(), "OldPassword123!", "á".repeat(40)), "INVALID_PASSWORD");
        service.changePassword(user.getId(), "OldPassword123!", "NewPassword123!");
        assertThat(passwords.matches("NewPassword123!", user.getPasswordHash())).isTrue();
        assertCode(() -> service.resetPassword(oldReset, "AnotherPassword123!"), "INVALID_OR_EXPIRED_TOKEN");
        verify(sessions).revokeAll(user.getId());
    }

    @Test
    void deliveryFailureReleasesCooldownAndPublicRequestDoesNotRevealFailure() {
        doThrow(new AuthException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_UNAVAILABLE", "Unavailable"))
                .when(mail).send(anyString(), anyString(), anyString());
        assertThatCode(() -> service.forgotPassword(user.getEmail())).doesNotThrowAnyException();
        assertThat(user.getPasswordReset()).isNull();
        assertCode(() -> service.sendRegistrationVerification(user), "EMAIL_UNAVAILABLE");
        assertThat(user.getEmailVerification()).isNull();
    }

    @Test
    void credentialVersionRejectsOldAndConcurrentSessionsEvenIfCleanupFails() {
        user.setEmailVerifiedAt(Instant.now());
        JwtService jwt = new JwtService(UUID.randomUUID().toString() + UUID.randomUUID(), 900000);
        AuthService auth = new AuthService(users, sessions, jwt);
        User stale = User.builder().id(user.getId()).authProvider(User.AuthProvider.LOCAL)
                .emailVerifiedAt(user.getEmailVerifiedAt()).status(User.UserStatus.ACTIVE).build();
        var old = auth.login(stale, "Old");
        when(sessions.findActive(old.sessionId())).thenReturn(AuthSession.builder().userId(user.getId()).credentialsVersion(0).build());
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("down")).when(sessions).revokeAll(any());
        service.changePassword(user.getId(), "OldPassword123!", "NewPassword123!");
        assertCode(() -> auth.authenticate(old.accessToken()), "UNAUTHORIZED");
        assertCode(() -> auth.refresh(old.refreshToken()), "UNAUTHORIZED");
        var concurrent = auth.login(stale, "Read before password change");
        when(sessions.findActive(concurrent.sessionId())).thenReturn(AuthSession.builder().userId(user.getId()).credentialsVersion(0).build());
        assertCode(() -> auth.authenticate(concurrent.accessToken()), "UNAUTHORIZED");
    }

    private boolean tryReset(String token) {
        try { service.resetPassword(token, "NewPassword123!"); return true; }
        catch (AuthException ex) { return false; }
    }

    private String lastToken() { return delivered.getLast().split("#token=")[1].split("\n")[0]; }
    private void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    // Thay MongoDB bằng thao tác đồng bộ; kiểm tra truy vấn Mongo riêng ở repository test.
    private class MemorySecurity extends AccountSecurityRepository {
        MemorySecurity() { super(null); }
        @Override public synchronized boolean issue(User snapshot, Purpose purpose, User.EmailToken token, Instant cutoff) {
            User.EmailToken previous = purpose == Purpose.VERIFY_EMAIL ? user.getEmailVerification() : user.getPasswordReset();
            if (previous != null && previous.sentAt().isAfter(cutoff)) { return false; }
            if (purpose == Purpose.VERIFY_EMAIL) { user.setEmailVerification(token); }
            else { user.setPasswordReset(token); }
            return true;
        }
        @Override public synchronized void clearFailedDelivery(ObjectId id, Purpose purpose, String hash) {
            if (purpose == Purpose.VERIFY_EMAIL) { user.setEmailVerification(null); }
            else { user.setPasswordReset(null); }
        }
        @Override public synchronized User verifyEmail(ObjectId id, String hash, Instant now) {
            if (user.getEmailVerifiedAt() != null || !valid(user.getEmailVerification(), hash, now)) { return null; }
            user.setEmailVerifiedAt(now); user.setEmailVerification(null); return user;
        }
        @Override public synchronized User resetPassword(User snapshot, String hash, String newHash, Instant now) {
            if (!valid(user.getPasswordReset(), hash, now)) { return null; }
            return updatePassword(newHash);
        }
        @Override public synchronized User changePassword(User snapshot, String newHash, Instant now) { return updatePassword(newHash); }
        private boolean valid(User.EmailToken token, String hash, Instant now) {
            return token != null && token.hash().equals(hash) && token.expiresAt().isAfter(now);
        }
        private User updatePassword(String hash) {
            user.setPasswordHash(hash); user.setPasswordReset(null);
            user.setCredentialsVersion(user.getCredentialsVersion() + 1); return user;
        }
    }
}

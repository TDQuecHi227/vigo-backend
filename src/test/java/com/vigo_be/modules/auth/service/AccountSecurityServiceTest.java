package com.vigo_be.modules.auth.service;

import com.vigo_be.infrastructure.integration.mail.AuthMailSender;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountSecurityServiceTest {

    private static final String NEW_PASSWORD = "NewPassword123!";
    private static final String OLD_PASSWORD_HASH = "existing-password-hash";

    @Mock
    private UserRepository users;
    @Mock
    private AccountSecurityRepository security;
    @Mock
    private AuthSessionRepository sessions;
    @Mock
    private PasswordEncoder passwords;
    @Mock
    private AuthMailSender mail;

    private AccountSecurityService accountSecurity;

    @BeforeEach
    void setUp() {
        accountSecurity = new AccountSecurityService(
                users,
                security,
                sessions,
                passwords,
                mail,
                "http://localhost:5173/verify-email",
                "http://localhost:5173/reset-password",
                86_400,
                900,
                60);
    }

    @Test
    void resetTokenCannotBeUsedAgainAfterSuccessfulReset() {
        ObjectId userId = new ObjectId("64b000000000000000000001");
        String token = token(userId);
        User user = localUser(userId);
        user.setPasswordReset(new User.EmailToken(hash(token), Instant.now().plusSeconds(900), Instant.now()));
        when(users.findById(userId)).thenReturn(Optional.of(user));
        when(passwords.matches(NEW_PASSWORD, OLD_PASSWORD_HASH)).thenReturn(false);
        when(passwords.encode(NEW_PASSWORD)).thenReturn("new-password-hash");
        when(security.resetPassword(eq(user), eq(hash(token)), eq("new-password-hash"), any(Instant.class)))
                .thenAnswer(invocation -> {
                    user.setPasswordHash("new-password-hash");
                    user.setPasswordReset(null);
                    return user;
                });

        accountSecurity.resetPassword(token, NEW_PASSWORD);
        assertEquals("new-password-hash", user.getPasswordHash());

        assertThrows(AuthException.class, () -> accountSecurity.resetPassword(token, "AnotherPassword456!"));

        assertEquals("new-password-hash", user.getPasswordHash());
        verify(security).resetPassword(eq(user), eq(hash(token)), eq("new-password-hash"), any(Instant.class));
        verify(sessions).revokeAll(userId);
    }

    @Test
    void resetTokenWithOneCharacterChangedIsRejectedBeforePasswordUpdate() {
        ObjectId userId = new ObjectId("64b000000000000000000002");
        String validToken = token(userId);
        String tamperedToken = changeOneTokenCharacter(validToken);
        User user = localUser(userId);
        user.setPasswordReset(new User.EmailToken(hash(validToken), Instant.now().plusSeconds(900), Instant.now()));
        when(users.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(AuthException.class, () -> accountSecurity.resetPassword(tamperedToken, NEW_PASSWORD));

        assertEquals(OLD_PASSWORD_HASH, user.getPasswordHash());
        verify(security, never()).resetPassword(any(User.class), any(String.class), any(String.class),
                any(Instant.class));
        verify(sessions, never()).revokeAll(any(ObjectId.class));
    }

    @Test
    void expiredResetTokenIsRejectedBeforePasswordUpdate() {
        ObjectId userId = new ObjectId("64b000000000000000000003");
        String token = token(userId);
        User user = localUser(userId);
        user.setPasswordReset(new User.EmailToken(hash(token), Instant.now().minusSeconds(1), Instant.now()));
        when(users.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(AuthException.class, () -> accountSecurity.resetPassword(token, NEW_PASSWORD));

        verify(security, never()).resetPassword(any(User.class), any(String.class), any(String.class),
                any(Instant.class));
        verify(sessions, never()).revokeAll(any(ObjectId.class));
    }

    @Test
    void forgotPasswordForUnknownEmailDoesNotSendEmailOrCreateResetToken() {
        when(users.findByEmail("missing@example.test")).thenReturn(Optional.empty());

        accountSecurity.forgotPassword("missing@example.test");

        verify(mail, never()).send(any(String.class), any(String.class), any(String.class));
        verify(security, never()).issue(any(User.class), eq(AccountSecurityRepository.Purpose.RESET_PASSWORD),
                any(User.EmailToken.class), any(Instant.class));
    }

    private User localUser(ObjectId userId) {
        User user = new User();
        user.setId(userId);
        user.setEmail("account@example.test");
        user.setPasswordHash(OLD_PASSWORD_HASH);
        user.setAuthProvider(User.AuthProvider.LOCAL);
        user.setStatus(User.UserStatus.ACTIVE);
        return user;
    }

    private String token(ObjectId userId) {
        byte[] randomBytes = new byte[32];
        for (int index = 0; index < randomBytes.length; index++) {
            randomBytes[index] = (byte) (index + 1);
        }
        return userId.toHexString() + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private String changeOneTokenCharacter(String token) {
        int characterIndex = token.length() - 1;
        char current = token.charAt(characterIndex);
        char replacement = current == 'A' ? 'B' : 'A';
        return token.substring(0, characterIndex) + replacement;
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}

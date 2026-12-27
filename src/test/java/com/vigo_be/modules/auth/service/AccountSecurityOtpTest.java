package com.vigo_be.modules.auth.service;

import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.vigo_be.infrastructure.integration.mail.AuthMailSender;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountSecurityOtpTest {

    private static final Pattern CODE_IN_EMAIL = Pattern.compile("(?s).*?([0-9]{6}).*");

    @Mock private UserRepository users;
    @Mock private AccountSecurityRepository security;
    @Mock private AuthSessionRepository sessions;
    @Mock private AuthMailSender mail;

    @Test
    void sendsSixDigitCodeAndStoresOnlyPasswordEncoderHash() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder);
        User user = pendingUser();
        when(security.issue(eq(user), eq(AccountSecurityRepository.Purpose.VERIFY_EMAIL),
                any(User.EmailToken.class), any(Instant.class))).thenReturn(true);

        service.sendRegistrationVerification(user);

        ArgumentCaptor<User.EmailToken> tokenCaptor = ArgumentCaptor.forClass(User.EmailToken.class);
        verify(security).issue(eq(user), eq(AccountSecurityRepository.Purpose.VERIFY_EMAIL),
                tokenCaptor.capture(), any(Instant.class));
        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(user.getEmail()), any(String.class), bodyCaptor.capture());
        Matcher matcher = CODE_IN_EMAIL.matcher(bodyCaptor.getValue());
        assertTrue(matcher.matches());
        String code = matcher.group(1);
        assertNotNull(tokenCaptor.getValue().expiresAt());
        assertTrue(encoder.matches(code, tokenCaptor.getValue().hash()));
        assertFalse(tokenCaptor.getValue().hash().equals(code));
    }

    @Test
    void displaysDayLongVerificationLifetimeAsTwentyFourHours() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder, 86_400);
        User user = pendingUser();
        when(security.issue(eq(user), eq(AccountSecurityRepository.Purpose.VERIFY_EMAIL),
                any(User.EmailToken.class), any(Instant.class))).thenReturn(true);

        service.sendRegistrationVerification(user);

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(user.getEmail()), any(String.class), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("24 gi\u1edd"));
    }

    @Test
    void activatesAccountOnlyAfterCorrectUnexpiredCode() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder);
        User user = pendingUser();
        User.EmailToken code = new User.EmailToken(encoder.encode("042731"),
                Instant.now().plusSeconds(300), Instant.now());
        user.setEmailVerification(code);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(security.verifyEmail(eq(user.getId()), eq(code.hash()), any(Instant.class))).thenReturn(user);

        service.verifyEmail(user.getEmail(), "042731");

        verify(security).verifyEmail(eq(user.getId()), eq(code.hash()), any(Instant.class));
    }

    @Test
    void rejectsWrongCodeAndIncrementsAttemptCount() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder);
        User user = pendingUser();
        User.EmailToken code = new User.EmailToken(encoder.encode("042731"),
                Instant.now().plusSeconds(300), Instant.now());
        user.setEmailVerification(code);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> service.verifyEmail(user.getEmail(), "111111"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_OR_EXPIRED_CODE", exception.getCode());
        verify(security).recordInvalidVerificationAttempt(user.getId(), code.hash());
        verify(security, never()).verifyEmail(any(), any(), any());
    }

    @Test
    void rejectsExpiredCodeWithoutCheckingPasswordOrRecordingAnotherAttempt() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder);
        User user = pendingUser();
        User.EmailToken code = new User.EmailToken(encoder.encode("042731"),
                Instant.now().minusSeconds(1), Instant.now().minusSeconds(30));
        user.setEmailVerification(code);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> service.verifyEmail(user.getEmail(), "042731"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_OR_EXPIRED_CODE", exception.getCode());
        verify(security, never()).recordInvalidVerificationAttempt(any(), any());
        verify(security, never()).verifyEmail(any(), any(), any());
    }

    @Test
    void rejectsCodeAfterMaximumAttemptsWithoutCheckingPassword() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        AccountSecurityService service = service(encoder);
        User user = pendingUser();
        User.EmailToken code = new User.EmailToken(encoder.encode("042731"),
                Instant.now().plusSeconds(300), Instant.now());
        user.setEmailVerification(code);
        user.setEmailVerificationAttempts(AccountSecurityRepository.MAX_VERIFICATION_ATTEMPTS);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> service.verifyEmail(user.getEmail(), "042731"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_OR_EXPIRED_CODE", exception.getCode());
        verify(security, never()).recordInvalidVerificationAttempt(any(), any());
        verify(security, never()).verifyEmail(any(), any(), any());
    }

    @Test
    void rejectsMalformedCodeBeforeLookingUpAccount() {
        AccountSecurityService service = service(new BCryptPasswordEncoder(4));

        AuthException exception = assertThrows(AuthException.class,
                () -> service.verifyEmail("person@example.test", "42731"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_OR_EXPIRED_CODE", exception.getCode());
        verify(users, never()).findByEmail(any(String.class));
    }

    private AccountSecurityService service(BCryptPasswordEncoder encoder) {
        return service(encoder, 600);
    }

    private AccountSecurityService service(BCryptPasswordEncoder encoder, long verifySeconds) {
        return new AccountSecurityService(users, security, sessions, encoder, mail,
                "http://localhost:5173/verify-email", "http://localhost:5173/reset-password",
                verifySeconds, 900, 60);
    }

    private User pendingUser() {
        User user = new User();
        user.setId(new ObjectId("64b0000000000000000000e2"));
        user.setEmail("person@example.test");
        user.setDisplayName("Test Person");
        user.setPasswordHash("stored-password-hash");
        user.setAuthProvider(User.AuthProvider.LOCAL);
        user.setSystemRole(User.SystemRole.USER);
        user.setStatus(User.UserStatus.PENDING_VERIFICATION);
        return user;
    }
}

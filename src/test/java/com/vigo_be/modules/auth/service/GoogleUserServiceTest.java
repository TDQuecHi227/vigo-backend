package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleUserServiceTest {

    private static final String ISSUER = "https://accounts.google.com";
    private static final String SUBJECT = "google-subject-1";

    @Mock
    private UserRepository users;
    @InjectMocks
    private GoogleUserService googleUsers;

    @Test
    void findOrCreateRejectsUnverifiedEmailAndInvalidIssuer() {
        AuthException unverified = assertThrows(AuthException.class,
                () -> googleUsers.findOrCreate(ISSUER, SUBJECT, "person@example.test", "Person", false));
        AuthException invalidIssuer = assertThrows(AuthException.class,
                () -> googleUsers.findOrCreate("https://attacker.test", SUBJECT,
                        "person@example.test", "Person", true));

        assertEquals(HttpStatus.UNAUTHORIZED, unverified.getStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, invalidIssuer.getStatus());
        verify(users, never()).save(any(User.class));
    }

    @Test
    void existingGoogleIdentityReturnsExistingActiveUser() {
        User existing = activeGoogleUser();
        when(users.findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT)).thenReturn(Optional.of(existing));

        User result = googleUsers.findOrCreate("accounts.google.com", SUBJECT,
                "different-email@example.test", "Different Name", true);

        assertSame(existing, result);
        verify(users, never()).findByEmail(any(String.class));
        verify(users, never()).save(any(User.class));
    }

    @Test
    void findOrCreateNormalizesEmailAndAssignsOrdinaryGoogleRole() {
        when(users.findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT)).thenReturn(Optional.empty());
        when(users.findByEmail("person@example.test")).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User created = googleUsers.findOrCreate(ISSUER, SUBJECT,
                " Person@Example.Test ", "Person", true);

        assertEquals("person@example.test", created.getEmail());
        assertEquals(ISSUER, created.getGoogleIssuer());
        assertEquals(SUBJECT, created.getGoogleSubject());
        assertEquals(User.AuthProvider.GOOGLE, created.getAuthProvider());
        assertEquals(User.SystemRole.USER, created.getSystemRole());
        assertEquals(User.UserStatus.ACTIVE, created.getStatus());
    }

    @Test
    void findOrCreateRejectsEmailAlreadyOwnedByAnotherAccount() {
        when(users.findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT)).thenReturn(Optional.empty());
        when(users.findByEmail("person@example.test")).thenReturn(Optional.of(new User()));

        AuthException exception = assertThrows(AuthException.class,
                () -> googleUsers.findOrCreate(ISSUER, SUBJECT,
                        "person@example.test", "Person", true));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(users, never()).save(any(User.class));
    }

    @Test
    void duplicateKeyRaceReturnsWinnerForSameGoogleIdentity() {
        User winner = activeGoogleUser();
        when(users.findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(users.findByEmail("person@example.test")).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenThrow(new DuplicateKeyException("unique index race"));

        User result = googleUsers.findOrCreate(ISSUER, SUBJECT,
                "person@example.test", "Person", true);

        assertSame(winner, result);
        verify(users, org.mockito.Mockito.times(2)).findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT);
    }

    @Test
    void duplicateKeyRaceWithoutWinnerReturnsLinkConflict() {
        when(users.findByGoogleIssuerAndGoogleSubject(ISSUER, SUBJECT)).thenReturn(Optional.empty());
        when(users.findByEmail("person@example.test")).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenThrow(new DuplicateKeyException("unique index race"));

        AuthException exception = assertThrows(AuthException.class,
                () -> googleUsers.findOrCreate(ISSUER, SUBJECT,
                        "person@example.test", "Person", true));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
    }

    private User activeGoogleUser() {
        User user = new User();
        user.setEmail("person@example.test");
        user.setAuthProvider(User.AuthProvider.GOOGLE);
        user.setGoogleIssuer(ISSUER);
        user.setGoogleSubject(SUBJECT);
        user.setStatus(User.UserStatus.ACTIVE);
        user.setSystemRole(User.SystemRole.USER);
        return user;
    }
}

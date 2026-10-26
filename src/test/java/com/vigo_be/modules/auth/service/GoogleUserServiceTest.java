package com.vigo_be.modules.auth.service;

import org.bson.types.ObjectId;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GoogleUserServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final GoogleUserService service = new GoogleUserService(users);
    private final String issuer = "https://accounts.google.com";

    @BeforeEach
    void emptyDatabase() {
        when(users.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void firstLoginCreatesGoogleUserUsingTheRequestedSchema() {
        User user = service.findOrCreate(issuer, "google-1", "user@example.test", "Nguyễn An", true);
        assertThat(user.getDisplayName()).isEqualTo("Nguyễn An");
        assertThat(user.getAuthProvider()).isEqualTo(User.AuthProvider.GOOGLE);
        assertThat(user.getStatus()).isEqualTo(User.UserStatus.ACTIVE);
        assertThat(user.getSystemRole()).isEqualTo(User.SystemRole.USER);
        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getGoogleSubject()).isEqualTo("google-1");
    }

    @Test
    void returningUserKeepsTheirIdentityAndRole() {
        User existing = User.builder().id(new ObjectId("010000000000000000000001")).displayName("An").status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
        when(users.findByGoogleIssuerAndGoogleSubject(issuer, "google-1")).thenReturn(Optional.of(existing));
        assertThat(service.findOrCreate(issuer, "google-1", "changed@example.test", "Tên khác", true))
                .isSameAs(existing);
    }

    @Test
    void localUserWithTheSameEmailMustNotBeAutomaticallyLinked() {
        when(users.findByEmail("user@example.test")).thenReturn(Optional.of(
                User.builder().authProvider(User.AuthProvider.LOCAL).build()));
        assertThatThrownBy(() -> service.findOrCreate(issuer, "google-1", "user@example.test", "An", true))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getCode()).isEqualTo("ACCOUNT_LINK_REQUIRED"));
    }

    @Test
    void disabledUserAndUnverifiedEmailAreRejected() {
        when(users.findByGoogleIssuerAndGoogleSubject(issuer, "google-1"))
                .thenReturn(Optional.of(User.builder().status(User.UserStatus.LOCKED).build()));
        assertThatThrownBy(() -> service.findOrCreate(issuer, "google-1", "user@example.test", "An", true))
                .isInstanceOfSatisfying(AuthException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(403));
        assertThatThrownBy(() -> service.findOrCreate(issuer, "google-2", "user@example.test", "An", false))
                .isInstanceOf(AuthException.class);
    }

    @Test
    void concurrentFirstLoginReturnsTheUserCreatedByTheOtherRequest() {
        User winner = User.builder().id(new ObjectId("010000000000000000000001")).status(User.UserStatus.ACTIVE).build();
        when(users.findByGoogleIssuerAndGoogleSubject(issuer, "google-1"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(users.save(any())).thenThrow(new DuplicateKeyException("concurrent insert"));
        assertThat(service.findOrCreate(issuer, "google-1", "user@example.test", "An", true)).isSameAs(winner);
    }
}

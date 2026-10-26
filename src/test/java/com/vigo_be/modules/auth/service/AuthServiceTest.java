package com.vigo_be.modules.auth.service;

import org.bson.types.ObjectId;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final MemorySessions sessions = new MemorySessions();
    private final JwtService jwt = new JwtService(UUID.randomUUID().toString() + UUID.randomUUID(), 900_000);
    private final AuthService service = new AuthService(users, sessions, jwt);
    private final User user = User.builder().id(new ObjectId("010000000000000000000001")).status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();

    AuthServiceTest() {
        when(users.findById(new ObjectId("010000000000000000000001"))).thenReturn(Optional.of(user));
    }

    @Test
    void eachDeviceGetsItsOwnTokensAndTheDatabaseOnlyKeepsAHash() {
        var phone = service.login(user, "Phone");
        var laptop = service.login(user, "Laptop");
        assertThat(phone.sessionId()).isNotEqualTo(laptop.sessionId());
        assertThat(sessions.findActive(phone.sessionId()).getRefreshTokenHash())
                .isNotEqualTo(phone.refreshToken()).hasSize(64);
        assertThat(service.authenticate(phone.accessToken()).user()).isSameAs(user);
        assertThat(service.listSessions(user.getId(), 0)).hasSize(2);
    }

    @Test
    void refreshRotatesTheTokenAndRejectsReuse() {
        var first = service.login(user, "Phone");
        var refreshed = service.refresh(first.refreshToken());
        assertThat(refreshed.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(refreshed.sessionId()).isEqualTo(first.sessionId());
        assertThatThrownBy(() -> service.refresh(first.refreshToken())).isInstanceOf(AuthException.class);
        assertThat(service.authenticate(refreshed.accessToken()).sessionId()).isEqualTo(first.sessionId());
    }

    @Test
    void onlyOneConcurrentRefreshMayUseTheSameToken() {
        var first = service.login(user, "Phone");
        var a = CompletableFuture.supplyAsync(() -> tryRefresh(first.refreshToken()));
        var b = CompletableFuture.supplyAsync(() -> tryRefresh(first.refreshToken()));
        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(true, false);
    }

    @Test
    void logoutImmediatelyRejectsAccessAndRefreshOnOneDeviceOnly() {
        var phone = service.login(user, "Phone");
        var laptop = service.login(user, "Laptop");
        service.logout(user.getId(), phone.sessionId());
        assertThatThrownBy(() -> service.authenticate(phone.accessToken())).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> service.refresh(phone.refreshToken())).isInstanceOf(AuthException.class);
        assertThat(service.authenticate(laptop.accessToken())).isNotNull();
    }

    @Test
    void logoutAllRevokesEveryDevice() {
        var phone = service.login(user, "Phone");
        var laptop = service.login(user, "Laptop");
        service.logoutAll(user.getId());
        assertThatThrownBy(() -> service.authenticate(phone.accessToken())).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> service.refresh(laptop.refreshToken())).isInstanceOf(AuthException.class);
    }

    @Test
    void anotherUserCannotRevokeTheOwnersDevice() {
        var phone = service.login(user, "Phone");
        assertThatThrownBy(() -> service.logout(new ObjectId("010000000000000000000099"), phone.sessionId()))
                .isInstanceOf(AuthException.class);
        assertThat(service.authenticate(phone.accessToken())).isNotNull();
    }

    @Test
    void disabledUserCannotLoginRefreshOrAccessAnApi() {
        var phone = service.login(user, "Phone");
        user.setStatus(User.UserStatus.LOCKED);
        assertThatThrownBy(() -> service.login(user, "Laptop")).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> service.refresh(phone.refreshToken())).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> service.authenticate(phone.accessToken())).isInstanceOf(AuthException.class);
    }

    private boolean tryRefresh(String token) {
        try { service.refresh(token); return true; }
        catch (AuthException ex) { return false; }
    }

    // Test logic thật của service; chỉ thay MongoDB bằng kho trong bộ nhớ.
    private static class MemorySessions extends AuthSessionRepository {
        private final Map<String, AuthSession> data = new HashMap<>();
        MemorySessions() { super(null); }
        @Override public synchronized AuthSession insert(AuthSession s) { data.put(s.getId().toHexString(), s); return s; }
        @Override public synchronized AuthSession findActive(String id) {
            var s = data.get(id);
            return s != null && s.getRevokedAt() == null ? s : null;
        }
        @Override public synchronized AuthSession rotate(String id, String oldHash, String newHash) {
            var s = findActive(id);
            if (s == null || !Objects.equals(s.getRefreshTokenHash(), oldHash)) { return null; }
            s.setRefreshTokenHash(newHash);
            return s;
        }
        @Override public synchronized boolean revoke(ObjectId userId, String id) {
            var s = findActive(id);
            if (s == null || !s.getUserId().equals(userId)) { return false; }
            s.setRevokedAt(Instant.now());
            s.setRefreshTokenHash(null);
            return true;
        }
        @Override public synchronized void revokeAll(ObjectId userId) {
            new ArrayList<>(data.keySet()).forEach(id -> revoke(userId, id));
        }
        @Override public synchronized List<AuthSession> listActive(ObjectId userId, int page) {
            return data.values().stream().filter(s -> s.getUserId().equals(userId) && s.getRevokedAt() == null)
                    .skip((long) page * 20).limit(20).toList();
        }
    }
}

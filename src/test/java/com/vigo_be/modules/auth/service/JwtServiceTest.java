package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class JwtServiceTest {
    private final String secret = UUID.randomUUID().toString() + UUID.randomUUID();
    private final Clock now = Clock.fixed(Instant.parse("2026-10-25T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void tokenIdentifiesTheUserAndOneDevice() {
        JwtService jwt = new JwtService(secret, 900_000, now);
        var identity = jwt.verifyAccessToken(jwt.createAccessToken("user-1", "device-1"));
        assertThat(identity).isEqualTo(new JwtService.AccessIdentity("user-1", "device-1"));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = new JwtService(secret, 1000, now).createAccessToken("user-1", "device-1");
        JwtService later = new JwtService(secret, 1000, Clock.offset(now, java.time.Duration.ofSeconds(2)));
        assertThatThrownBy(() -> later.verifyAccessToken(token)).isInstanceOf(AuthException.class);
    }

    @Test
    void anotherSigningKeyAndMalformedTokensAreRejected() {
        JwtService jwt = new JwtService(secret, 900_000, now);
        String token = jwt.createAccessToken("user-1", "device-1");
        JwtService attacker = new JwtService(UUID.randomUUID().toString() + UUID.randomUUID(), 900_000, now);
        assertThatThrownBy(() -> attacker.verifyAccessToken(token)).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> jwt.verifyAccessToken("invalid")).isInstanceOf(AuthException.class);
    }
}

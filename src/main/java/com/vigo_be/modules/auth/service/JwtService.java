package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expirationMs;
    private final Clock clock;

    @Autowired
    public JwtService(@Value("${jwt.secret}") String secret,
                      @Value("${jwt.access-token-expiration:900000}") long expirationMs) {
        this(secret, expirationMs, Clock.systemUTC());
    }

    JwtService(String secret, long expirationMs, Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        if (expirationMs < 1000) {
            throw new IllegalArgumentException("JWT access expiration must be at least 1000 ms");
        }
        this.expirationMs = expirationMs;
        this.clock = clock;
    }

    public String createAccessToken(String userId, String sessionId) {
        return Jwts.builder().issuer("vigo").subject(userId)
                .id(UUID.randomUUID().toString())
                .claim("type", "access").claim("sid", sessionId)
                .issuedAt(Date.from(clock.instant()))
                .expiration(Date.from(clock.instant().plusMillis(expirationMs)))
                .signWith(key).compact();
    }

    public AccessIdentity verifyAccessToken(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).requireIssuer("vigo")
                    .require("type", "access").clock(() -> Date.from(clock.instant()))
                    .build().parseSignedClaims(token).getPayload();
            String sessionId = claims.get("sid", String.class);
            if (claims.getSubject() == null || claims.getSubject().isBlank()
                    || sessionId == null || sessionId.isBlank() || claims.getExpiration() == null) {
                throw AuthException.unauthorized();
            }
            return new AccessIdentity(claims.getSubject(), sessionId);
        } catch (JwtException | IllegalArgumentException ex) {
            throw AuthException.unauthorized();
        }
    }

    public long expiresInSeconds() {
        return expirationMs / 1000;
    }

    public record AccessIdentity(String userId, String sessionId) {
    }
}

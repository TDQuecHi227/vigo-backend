package com.vigo_be.modules.trip.service;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class TripInvitationSettings {

    private final Duration defaultTtl;
    private final URI acceptPageUri;

    public TripInvitationSettings(
            @Value("${app.trip-invitations.default-ttl}")
            String defaultTtl,

            @Value("${app.trip-invitations.accept-page-url}")
            String acceptPageUrl) {

        this.defaultTtl = Duration.parse(defaultTtl);

        if (this.defaultTtl.isZero()
                || this.defaultTtl.isNegative()) {
            throw new IllegalArgumentException(
                    "Invitation TTL must be positive"
            );
        }

        this.acceptPageUri = URI.create(acceptPageUrl);

        boolean validScheme =
                "https".equalsIgnoreCase(acceptPageUri.getScheme())
                || "http".equalsIgnoreCase(acceptPageUri.getScheme());

        if (!validScheme
                || acceptPageUri.getHost() == null
                || acceptPageUri.getRawQuery() != null
                || acceptPageUri.getRawFragment() != null) {
            throw new IllegalArgumentException(
                    "Invitation page URL must be an absolute HTTP(S) URL "
                            + "without query or fragment"
            );
        }
    }

    public Instant resolveExpiresAt(
            Instant requestedExpiresAt,
            Instant now) {

        Instant expiresAt = requestedExpiresAt != null
                ? requestedExpiresAt
                : now.plus(defaultTtl);

        if (!expiresAt.isAfter(now)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Expiration must be in the future"
            );
        }

        return expiresAt;
    }

    public String createInvitationUrl(String token) {
        return UriComponentsBuilder
                .fromUri(acceptPageUri)
                .fragment("token=" + token)
                .build()
                .encode()
                .toUriString();
    }
}
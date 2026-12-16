package com.vigo_be.modules.trip.service;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class TripInvitationSettings {

    private static final Duration INVITATION_TTL = Duration.ofDays(7);

    private final URI acceptPageUri;

    public TripInvitationSettings(

            @Value("${app.trip-invitations.accept-page-url}")
            String acceptPageUrl) {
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

    public Instant expiresAt(Instant createdAt) {
        return createdAt.plus(INVITATION_TTL);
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

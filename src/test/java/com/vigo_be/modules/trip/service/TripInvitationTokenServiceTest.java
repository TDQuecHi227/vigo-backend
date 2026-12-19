package com.vigo_be.modules.trip.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripInvitationTokenServiceTest {

    private final TripInvitationTokenService service = new TripInvitationTokenService();

    @Test
    void generatedTokenHasExpectedUrlSafeFormat() {
        String token = service.generateToken();

        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]{43}"));
    }

    @Test
    void generatedTokensAreDifferent() {
        assertNotEquals(service.generateToken(), service.generateToken());
    }

    @Test
    void hashesValidTokenAsStableSha256Hex() {
        String token = service.generateToken();

        String firstHash = service.hashToken(token);

        assertEquals(64, firstHash.length());
        assertEquals(firstHash, service.hashToken(token));
    }

    @Test
    void rejectsMalformedOrMissingToken() {
        for (String token : new String[] { null, "", "short token", "a".repeat(42), "a".repeat(42) + "!" }) {
            ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                    () -> service.hashToken(token));
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        }
    }
}

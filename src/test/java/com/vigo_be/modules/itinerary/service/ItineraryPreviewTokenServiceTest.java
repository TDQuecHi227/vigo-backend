package com.vigo_be.modules.itinerary.service;

import java.time.Instant;
import java.util.List;

import tools.jackson.databind.ObjectMapper;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItineraryPreviewTokenServiceTest {

    private static final String SECRET = "unit-test-secret-that-is-long-enough";

    private ItineraryPreviewTokenService service(String secret) {
        return new ItineraryPreviewTokenService(secret, new ObjectMapper());
    }

    @Test
    void itemDeletionTokenRoundTripsClaims() {
        ItineraryPreviewTokenService service = service(SECRET);
        Instant expiry = Instant.now().plusSeconds(60);

        String token = service.generateItemDeletionToken(
                "actor", "trip", "item", 3, 8, 2, 1, expiry);

        var claims = service.parseAndVerifyItemDeletionToken(token);
        assertEquals("ITEM_DELETION", claims.purpose());
        assertEquals("actor", claims.actorId());
        assertEquals("trip", claims.tripId());
        assertEquals("item", claims.itemId());
        assertEquals(3, claims.itemVersion());
        assertEquals(8, claims.collaborationVersion());
        assertEquals(2, claims.voteCount());
        assertEquals(1, claims.commentCount());
    }

    @Test
    void dateRangeTokenRoundTripsClaimsAndNormalizesNullLists() {
        ItineraryPreviewTokenService service = service(SECRET);
        Instant start = Instant.parse("2026-12-20T00:00:00Z");
        Instant end = Instant.parse("2026-12-22T00:00:00Z");

        String token = service.generateDateRangeToken(
                "actor", "trip", start, end, 9, null, List.of("item-1"), 2, 4,
                Instant.now().plusSeconds(60));

        var claims = service.parseAndVerifyDateRangeToken(token);
        assertEquals("DATE_RANGE_CHANGE", claims.purpose());
        assertEquals(start, claims.newStartDate());
        assertEquals(end, claims.newEndDate());
        assertEquals(List.of(), claims.removedDayIds());
        assertEquals(List.of("item-1"), claims.removedItemIds());
        assertEquals(9, claims.collaborationVersion());
    }

    @Test
    void rejectsMissingMalformedTamperedAndExpiredTokens() {
        ItineraryPreviewTokenService service = service(SECRET);

        assertThrows(ItineraryConflictException.class,
                () -> service.parseAndVerifyItemDeletionToken(null));
        ResponseStatusException malformed = assertThrows(ResponseStatusException.class,
                () -> service.parseAndVerifyItemDeletionToken("not-a-token"));
        assertEquals(HttpStatus.BAD_REQUEST, malformed.getStatusCode());

        String valid = service.generateItemDeletionToken("actor", "trip", "item", 1, 1, 0, 0,
                Instant.now().plusSeconds(60));
        String tampered = valid.substring(0, valid.length() - 1)
                + (valid.endsWith("A") ? "B" : "A");
        assertThrows(ResponseStatusException.class,
                () -> service.parseAndVerifyItemDeletionToken(tampered));

        String expired = service.generateDateRangeToken("actor", "trip", Instant.now(), Instant.now(),
                1, List.of(), List.of(), 0, 0, Instant.now().minusSeconds(2));
        assertThrows(ItineraryConflictException.class,
                () -> service.parseAndVerifyDateRangeToken(expired));
    }

    @Test
    void tokenSignedWithDifferentSecretCannotBeVerified() {
        ItineraryPreviewTokenService issuer = service(SECRET);
        ItineraryPreviewTokenService verifier = service("different-unit-test-secret");
        String token = issuer.generateItemDeletionToken("actor", "trip", "item", 1, 1, 0, 0,
                Instant.now().plusSeconds(60));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> verifier.parseAndVerifyItemDeletionToken(token));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }
}

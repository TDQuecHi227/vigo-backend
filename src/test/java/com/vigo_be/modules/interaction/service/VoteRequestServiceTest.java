package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.VoteRequest;
import com.vigo_be.modules.interaction.repository.VoteRequestRepository;
import com.vigo_be.modules.interaction.repository.VoteRequestWriteRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoteRequestServiceTest {

    @Mock private VoteRequestRepository requests;
    @Mock private VoteRequestWriteRepository writes;
    @InjectMocks private VoteRequestService service;

    @Test
    void createsStableRequestIdsButKeepsActorRouteAndKeyDistinct() {
        ObjectId actor = new ObjectId("64b000000000000000000051");
        ObjectId trip = new ObjectId("64b000000000000000000052");
        ObjectId item = new ObjectId("64b000000000000000000053");

        String requestId = service.requestId(actor, trip, item, "key-1");

        assertEquals(requestId, service.requestId(actor, trip, item, "key-1"));
        assertNotEquals(requestId, service.requestId(actor, trip, item, "key-2"));
        assertNotEquals(requestId, service.requestId(new ObjectId(), trip, item, "key-1"));
    }

    @Test
    void rejectsMissingBlankAndOverlongIdempotencyKeys() {
        ObjectId actor = new ObjectId();
        assertThrows(InteractionException.class, () -> service.requestId(actor, "/votes", null));
        assertThrows(InteractionException.class, () -> service.requestId(actor, "/votes", "  "));
        assertThrows(InteractionException.class, () -> service.requestId(actor, "/votes", "k".repeat(129)));
    }

    @Test
    void fingerprintsValuesWithLengthPrefixesToAvoidConcatenationCollisions() {
        assertNotEquals(service.fingerprint("ab", "c"), service.fingerprint("a", "bc"));
        assertEquals(service.fingerprint("same", null), service.fingerprint("same", null));
    }

    @Test
    void ignoresExpiredRequestButRejectsReusingActiveKeyWithDifferentPayload() {
        Instant now = Instant.now();
        VoteRequest expired = new VoteRequest();
        expired.setExpiresAt(now.minusSeconds(1));
        expired.setResponse(new com.vigo_be.modules.interaction.dto.response.VoteResponse());
        when(requests.findById("expired")).thenReturn(Optional.of(expired));
        assertNull(service.findStored("expired", "hash", now));

        VoteRequest active = new VoteRequest();
        active.setExpiresAt(now.plusSeconds(60));
        active.setResponse(new com.vigo_be.modules.interaction.dto.response.VoteResponse());
        active.setPayloadHash("original");
        when(requests.findById("active")).thenReturn(Optional.of(active));
        assertThrows(InteractionException.class, () -> service.findStored("active", "different", now));
    }

    @Test
    void savesResultWithTwentyFourHourExpiry() {
        Instant now = Instant.now();
        VoteRequest request = new VoteRequest();
        request.setId("request-id");

        service.saveStored(request, now);

        assertEquals(now, request.getCreatedAt());
        assertEquals(now.plusSeconds(86400), request.getExpiresAt());
        verify(writes).saveResult(request, now);
    }
}

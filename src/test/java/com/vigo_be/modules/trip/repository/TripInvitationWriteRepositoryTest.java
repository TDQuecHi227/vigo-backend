package com.vigo_be.modules.trip.repository;

import java.time.Instant;

import com.mongodb.client.result.UpdateResult;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripInvitationWriteRepositoryTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b0000000000000000000e7");
    private static final ObjectId INVITATION_ID = new ObjectId("64b0000000000000000000e8");

    @Mock private MongoTemplate mongo;
    @InjectMocks private TripInvitationWriteRepository repository;

    @Test
    void appendsInvitationWhenTripExists() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        assertTrue(repository.append(TRIP_ID, new TripInvitation(), Instant.now()));
    }

    @Test
    void returnsFalseWhenTripDoesNotMatchForAppendOrDeliveryUpdate() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(0L, 0L, null));

        assertFalse(repository.append(TRIP_ID, new TripInvitation(), Instant.now()));
        assertFalse(repository.updateEmailDelivery(TRIP_ID, INVITATION_ID, "hash", EmailDeliveryStatus.FAILED, null));
    }

    @Test
    void updatesDeliveryTimestampAndMarksActiveInvitationConsumed() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        assertTrue(repository.updateEmailDelivery(TRIP_ID, INVITATION_ID, "hash", EmailDeliveryStatus.SENT,
                Instant.now()));
        assertTrue(repository.markConsumed(TRIP_ID, INVITATION_ID, "hash", Instant.now()));
    }

    @Test
    void canClearDeliveryTimestampWhenEmailSendingFailed() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        assertTrue(repository.updateEmailDelivery(TRIP_ID, INVITATION_ID, "hash", EmailDeliveryStatus.FAILED, null));
    }
}

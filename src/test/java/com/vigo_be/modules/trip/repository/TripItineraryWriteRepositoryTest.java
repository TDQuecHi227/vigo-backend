package com.vigo_be.modules.trip.repository;

import java.time.Instant;

import com.mongodb.client.result.UpdateResult;
import com.vigo_be.modules.trip.model.Trip;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripItineraryWriteRepositoryTest {

    @Mock private MongoTemplate mongo;
    @InjectMocks private TripItineraryWriteRepository repository;

    @Test
    void initializesCollaborationVersionWhenSavingFirstSchedule() {
        Trip trip = trip();
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        assertTrue(repository.saveSchedule(trip, null, Instant.now()));

        assertEquals(1L, trip.getCollaborationVersion());
        assertTrue(repository.saveTripDetails(trip, 1L, Instant.now()));
        assertEquals(2L, trip.getCollaborationVersion());
    }

    @Test
    void leavesTripVersionAloneWhenCompareAndSetDoesNotMatch() {
        Trip trip = trip();
        trip.setCollaborationVersion(3L);
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Trip.class)))
                .thenReturn(UpdateResult.acknowledged(0L, 0L, null));

        assertFalse(repository.saveSchedule(trip, 2L, Instant.now()));
        assertFalse(repository.saveTripDetails(trip, 2L, Instant.now()));

        assertEquals(3L, trip.getCollaborationVersion());
    }

    private Trip trip() {
        Trip trip = new Trip();
        trip.setId(new ObjectId("64b0000000000000000000e6"));
        trip.setName("Da Nang");
        return trip;
    }
}

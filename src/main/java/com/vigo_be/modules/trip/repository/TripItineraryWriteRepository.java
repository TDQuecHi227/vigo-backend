package com.vigo_be.modules.trip.repository;

import java.time.Instant;

import com.vigo_be.modules.trip.model.Trip;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TripItineraryWriteRepository {

        private final MongoTemplate mongo;

        public boolean saveSchedule(
                Trip trip,
                Long expectedVersion,
                Instant now
        ) {
                Query query = Query.query(
                        Criteria.where("_id").is(trip.getId())
                                .and("collaborationVersion").is(expectedVersion)
                );

                long nextVersion = expectedVersion == null
                        ? 1L
                        : expectedVersion + 1;

                Update update = new Update()
                        .set("itineraryDays", trip.getItineraryDays())
                        .set("collaborationVersion", nextVersion)
                        .set("updatedAt", now);

                boolean saved = mongo.updateFirst(query, update, Trip.class).getMatchedCount() == 1;
                if (saved) {
                        trip.setCollaborationVersion(nextVersion);
                        trip.setUpdatedAt(now);
                }
                return saved;
        }
        public boolean saveTripDetails(
                Trip trip,
                Long expectedVersion,
                Instant now
        ) {
                Query query = Query.query(
                        Criteria.where("_id").is(trip.getId())
                                .and("collaborationVersion").is(expectedVersion)
                );

                long nextVersion = expectedVersion == null
                        ? 1L
                        : expectedVersion + 1;

                Update update = new Update()
                        .set("name", trip.getName())
                        .set("destination", trip.getDestination())
                        .set("areaId", trip.getAreaId())
                        .set("latitude", trip.getLatitude())
                        .set("longitude", trip.getLongitude())
                        .set("startDate", trip.getStartDate())
                        .set("endDate", trip.getEndDate())
                        .set("estimatedBudget", trip.getEstimatedBudget())
                        .set("itineraryDays", trip.getItineraryDays())
                        .set("collaborationVersion", nextVersion)
                        .set("updatedAt", now);

                boolean saved = mongo.updateFirst(query, update, Trip.class).getMatchedCount() == 1;
                if (saved) {
                        trip.setCollaborationVersion(nextVersion);
                        trip.setUpdatedAt(now);
                }
                return saved;
        }
}

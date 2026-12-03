package com.vigo_be.modules.trip.repository;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TripInvitationWriteRepository {

    private final MongoTemplate mongo;

    public boolean append(
            ObjectId tripId,
            TripInvitation invitation,
            Instant now) {

        // Hỗ trợ document cũ có invitations bị thiếu hoặc null.
        Query initializeQuery = Query.query(
                Criteria.where("_id").is(tripId)
                        .and("invitations").is(null)
        );

        mongo.updateFirst(
                initializeQuery,
                new Update().set("invitations", List.of()),
                Trip.class
        );

        Query query = Query.query(
                Criteria.where("_id").is(tripId)
        );

        Update update = new Update()
                .push("invitations", invitation)
                .set("updatedAt", now);

        return mongo.updateFirst(query, update, Trip.class)
                .getMatchedCount() == 1;
    }

    public boolean updateEmailDelivery(
            ObjectId tripId,
            ObjectId invitationId,
            String tokenHash,
            EmailDeliveryStatus deliveryStatus,
            Instant lastSentAt) {

        Criteria invitationCriteria = Criteria
                .where("_id").is(invitationId)
                .and("tokenHash").is(tokenHash);

        Query query = Query.query(
                Criteria.where("_id").is(tripId)
                        .and("invitations")
                        .elemMatch(invitationCriteria)
        );

        Update update = new Update()
                .set(
                        "invitations.$.emailDeliveryStatus",
                        deliveryStatus
                );

        if (lastSentAt == null) {
            update.unset("invitations.$.lastSentAt");
        } else {
            update.set(
                    "invitations.$.lastSentAt",
                    lastSentAt
            );
        }

        return mongo.updateFirst(query, update, Trip.class)
                .getMatchedCount() == 1;
    }

    public boolean markConsumed(
            ObjectId tripId,
            ObjectId invitationId,
            String tokenHash,
            Instant now) {

        Criteria invitationCriteria = Criteria
                .where("_id").is(invitationId)
                .and("tokenHash").is(tokenHash)
                .and("status").is(TripInvitationStatus.ACTIVE);

        Query query = Query.query(
                Criteria.where("_id").is(tripId)
                        .and("invitations")
                        .elemMatch(invitationCriteria)
        );

        Update update = new Update()
                .set("invitations.$.status", TripInvitationStatus.CONSUMED)
                .set("updatedAt", now);

        return mongo.updateFirst(query, update, Trip.class)
                .getMatchedCount() == 1;
    }
}
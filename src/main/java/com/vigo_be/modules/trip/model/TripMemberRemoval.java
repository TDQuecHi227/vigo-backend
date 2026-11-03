package com.vigo_be.modules.trip.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "trip_member_removals")
@CompoundIndex(
        name = "trip_member_removal_unique",
        def = "{'tripId': 1, 'userId': 1}",
        unique = true
)
public class TripMemberRemoval {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId userId;
    private ObjectId removedBy;
    private Instant lastRemovedAt;
}
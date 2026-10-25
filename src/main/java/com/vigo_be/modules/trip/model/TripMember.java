package com.vigo_be.modules.trip.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "trip_members")
public class TripMember {

    @Id
    private ObjectId id;

    private ObjectId userId;
    private ObjectId tripId;
    private TripRole role;
    private Instant joinedAt;

    public enum TripRole {
        ORGANIZER,
        MEMBER,
        VIEWER
    }
}

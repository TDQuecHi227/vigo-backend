package com.vigo_be.modules.audit.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "activity_logs")
@CompoundIndex(name = "trip_activity_timeline", def = "{'tripId': 1, 'createdAt': -1}")
public class ActivityLog {

    @Id
    private ObjectId id;

    private ObjectId actorId;
    @Indexed(unique = true, sparse = true)
    private String eventId;
    private ObjectId tripId;
    private String action;
    private String entityType;
    private ObjectId entityId;
    private String description;
    private Instant createdAt;
}

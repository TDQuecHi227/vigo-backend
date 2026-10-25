package com.vigo_be.modules.audit.model;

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
@Document(collection = "activity_logs")
public class ActivityLog {

    @Id
    private ObjectId id;

    private ObjectId actorId;
    private String action;
    private String entityType;
    private Object entityId;
    private String description;
    private Instant createdAt;
}

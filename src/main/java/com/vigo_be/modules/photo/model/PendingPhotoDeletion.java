package com.vigo_be.modules.photo.model;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("pending_photo_deletions")
public record PendingPhotoDeletion(
        @Id ObjectId id,
        String publicId,
        @Indexed Instant nextAttemptAt) {
}

package com.vigo_be.modules.photo.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "trip_photos")
@CompoundIndex(name = "trip_item_photos_created", def = "{'tripId': 1, 'itineraryItemId': 1, 'createdAt': -1}")
public class TripPhoto {

    @Id
    private ObjectId id;

    @Indexed
    private ObjectId tripId;
    private ObjectId itineraryItemId;
    private ObjectId uploaderUserId;

    private String cloudinaryPublicId;
    private String format;
    private long fileSizeBytes;
    private Integer width;
    private Integer height;
    private String caption;
    private Instant createdAt;
}

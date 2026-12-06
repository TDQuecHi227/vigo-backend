package com.vigo_be.modules.trip.model.embedded;

import java.time.Instant;

import com.vigo_be.modules.place.model.PlaceCategory;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;

@Getter
@Setter
@NoArgsConstructor
public class ItineraryItem {

    @Id
    private ObjectId id;

    private String title;
    private Integer order;
    private String startTime;
    private String endTime;
    private String note;
    private ObjectId placeId;
    private PlaceCategory category;
    private Boolean flexible;
    private Long version;
    private Instant updatedAt;
}

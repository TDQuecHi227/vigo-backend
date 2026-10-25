package com.vigo_be.modules.trip.model.embedded;

import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;

@Getter
@Setter
@NoArgsConstructor
public class ItineraryDay {

    @Id
    private ObjectId id;

    private Instant date;
    private List<ItineraryItem> items;
}

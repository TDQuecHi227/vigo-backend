package com.vigo_be.modules.trip.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "trips")
public class Trip {

    @Id
    private ObjectId id;

    private String name;
    private String destination;
    private String areaId;
    private Double latitude;
    private Double longitude;
    private Instant startDate;
    private Instant endDate;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal estimatedBudget;

    private List<TripInvitation> invitations;
    private List<ItineraryDay> itineraryDays;
    private Long collaborationVersion;
    private Instant updatedAt;
}

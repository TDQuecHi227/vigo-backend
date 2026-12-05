package com.vigo_be.modules.place.model;

import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "places")
@CompoundIndexes({
        @CompoundIndex(name = "provider_external_place_unique",
                def = "{'externalPlaceId': 1, 'provider': 1}", unique = true),
        @CompoundIndex(name = "curated_food_lookup",
                def = "{'destinationKey': 1, 'isCuratedLocal': 1, 'mealSlots': 1}")
})
public class Place {

    @Id
    private ObjectId id;

    private String externalPlaceId;
    private PlaceProvider provider;
    private String name;
    private String address;
    private Double latitude;
    private Double longitude;
    private Double rating;
    private Integer priceLevel;
    private String imageUrl;
    private String phone;
    private String website;
    private Object openingHours;
    private List<String> categories;
    private String description;
    private String destinationKey;
    private List<MealSlot> mealSlots;
    private List<String> specialties;
    private Boolean isCuratedLocal;
    private String sourceAttribution;
    private String sourceUrl;
    private Instant updatedAt;

    public enum PlaceProvider {
        GOONG,
        VIGO_CURATED
    }
}

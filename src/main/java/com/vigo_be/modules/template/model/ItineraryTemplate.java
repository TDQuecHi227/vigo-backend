package com.vigo_be.modules.template.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Collection placeholder with only MongoDB identity.
 * TODO: Define business fields when the missing diagram schema is available.
 */
@Getter
@Setter
@NoArgsConstructor
@Document(collection = "itinerary_templates")
public class ItineraryTemplate {

    @Id
    private ObjectId id;
}

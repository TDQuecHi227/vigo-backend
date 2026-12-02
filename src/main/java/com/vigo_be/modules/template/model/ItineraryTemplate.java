package com.vigo_be.modules.template.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** An administrator-managed itinerary blueprint, separate from user trips. */
@Getter
@Setter
@NoArgsConstructor
@Document(collection = "itinerary_templates")
public class ItineraryTemplate {

    @Id
    private ObjectId id;

    private String name;
    private String description;
    @Indexed
    private String destination;
    private int durationDays;
    private BigDecimal estimatedBudget;
    private List<String> tags;
    private List<TemplateDay> days;
    @Indexed
    private TemplateStatus status;
    private ObjectId createdBy;
    private ObjectId updatedBy;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant publishedAt;

    public enum TemplateStatus {
        DRAFT,
        PUBLISHED
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class TemplateDay {
        private int dayNumber;
        private List<TemplateActivity> activities;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class TemplateActivity {
        private String title;
        private int order;
        private String startTime;
        private String endTime;
        private String note;
        private ObjectId placeId;
    }
}

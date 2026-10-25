package com.vigo_be.modules.moderation.model;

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
@Document(collection = "reports")
public class Report {

    @Id
    private ObjectId id;

    private ObjectId reporterId;
    private ObjectId handledById;
    private ReportType type;
    private ReportTargetType targetType;
    private Object targetId;
    private String description;
    private ReportStatus status;
    private Integer reportCount;
    private Instant createdAt;
    private Instant resolvedAt;

    public enum ReportType {
        USER_REPORT,
        DATA_INCIDENT
    }
    
    public enum ReportTargetType {
        USER,
        TRIP,
        COMMENT,
        EXPENSE
    }

    public enum ReportStatus {
        PENDING,
        PROCESSING,
        RESOLVED
    }
}

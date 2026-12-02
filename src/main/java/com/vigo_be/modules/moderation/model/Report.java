package com.vigo_be.modules.moderation.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "reports")
@CompoundIndex(name = "report_target_dedup", def = "{'reporterId': 1, 'targetType': 1, 'targetId': 1}", unique = true)
@CompoundIndex(name = "report_admin_queue", def = "{'status': 1, 'createdAt': -1}")
public class Report {

    @Id
    private ObjectId id;

    private ObjectId reporterId;
    private ObjectId handledById;
    private ReportType type;
    private ReportTargetType targetType;
    private ObjectId targetId;
    private String description;
    private ReportStatus status;
    private Integer reportCount;
    private Instant createdAt;
    private Instant resolvedAt;
    private String resolutionNote;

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
        RESOLVED,
        DISMISSED
    }
}

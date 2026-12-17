package com.vigo_be.modules.finance.model;

import java.math.BigDecimal;
import java.time.Instant;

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
@Document(collection = "settlements")
public class Settlement {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId fromMemberId;
    private ObjectId toMemberId;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    private SettlementStatus status;

    /** Field name follows the database diagram, including its spelling. */
    private Instant createAt;

    private Instant confirmAt;
    private Instant updatedAt;
    private ObjectId createdBy;
    private String note;

    public enum SettlementStatus {
        PENDING_CONFIRMATION,
        CONFIRMED,
        REJECTED,
        CANCELED
    }
}

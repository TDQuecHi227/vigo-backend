package com.vigo_be.modules.finance.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.finance.model.embedded.ExpenseShare;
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
@Document(collection = "expenses")
public class Expense {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId payerId;
    private String description;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    private SplitMethod splitMethod;
    private Instant createdAt;
    private Instant updatedAt;
    private List<ExpenseShare> shares;
    private ObjectId createdBy;
    private ExpenseCategory category;
    private Instant expenseDate;
    private ObjectId itineraryItemId;

    public enum SplitMethod {
        EQUAL
    }

    public enum ExpenseCategory {
        FOOD,
        TRANSPORT,
        HOTEL,
        TICKETS,
        SHOPPING,
        OTHER
    }
}

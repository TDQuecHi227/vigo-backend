package com.vigo_be.modules.finance.model.embedded;

import java.math.BigDecimal;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

@Getter
@Setter
@NoArgsConstructor
public class ExpenseShare {

    private ObjectId memberId;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    private Double ratio;
}

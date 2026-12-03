package com.vigo_be.modules.finance.dto.response;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.finance.model.Expense;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ExpenseResponse {

    private String id;
    private String tripId;
    private String payerId;
    private String payerName;
    private String createdBy;
    private String description;
    private long amount;
    private Expense.SplitMethod splitMethod;
    private Expense.ExpenseCategory category;
    private Instant expenseDate;
    private String itineraryItemId;
    private Instant createdAt;
    private Instant updatedAt;
    private List<ExpenseShareResponse> shares;
}

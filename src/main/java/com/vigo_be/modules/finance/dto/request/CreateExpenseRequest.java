package com.vigo_be.modules.finance.dto.request;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.finance.model.Expense;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateExpenseRequest {

    @NotBlank
    @Size(max = 200)
    private String description;

    @NotNull
    @Min(1)
    private Long amount;

    private String payerId;

    @NotNull
    private Expense.SplitMethod splitMethod;

    private Expense.ExpenseCategory category;
    private Instant expenseDate;
    private String itineraryItemId;
    private List<String> participantIds;

    @Valid
    private List<ExpenseShareRequest> shares;
}

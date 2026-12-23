package com.vigo_be.modules.template.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTripFromTemplateRequest(
        @NotBlank @Size(max = 160) String name,
        @NotNull LocalDate startDate,
        @DecimalMin("0.0") @Digits(integer = 19, fraction = 0) BigDecimal estimatedBudget
) {
}

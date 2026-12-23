package com.vigo_be.modules.finance.dto.request;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateSettlementRequest {

    private String fromMemberId;

    @NotBlank
    private String toMemberId;

    @NotNull
    @DecimalMin("1")
    @DecimalMax("9007199254740991")
    @Digits(integer = 16, fraction = 0)
    private BigDecimal amount;

    @Size(max = 300)
    private String note;
}

package com.vigo_be.modules.finance.dto.request;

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
public class CreateSettlementRequest {

    private String fromMemberId;

    @NotBlank
    private String toMemberId;

    @NotNull
    @Min(1)
    private Long amount;

    @Size(max = 300)
    private String note;
}

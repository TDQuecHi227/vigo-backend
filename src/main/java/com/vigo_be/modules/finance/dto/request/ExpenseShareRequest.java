package com.vigo_be.modules.finance.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ExpenseShareRequest {

    private String memberId;
    private Long amount;
    private Double ratio;
}

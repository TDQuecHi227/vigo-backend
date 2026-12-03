package com.vigo_be.modules.finance.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseShareResponse {

    private String memberId;
    private String memberName;
    private long amount;
    private Double ratio;
}

package com.vigo_be.modules.finance.dto.response;

import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TripBalancesResponse {

    private String tripId;
    private long estimatedBudget;
    private long totalSpent;
    private long remainingBudget;
    private long myPaid;
    private long myShare;
    private long myNetBalance;
    private List<MemberBalanceResponse> members;
    private List<SuggestedTransferResponse> suggestedTransfers;
}

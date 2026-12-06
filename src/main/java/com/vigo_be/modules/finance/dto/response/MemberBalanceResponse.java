package com.vigo_be.modules.finance.dto.response;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class MemberBalanceResponse {

    private String userId;
    private String fullName;
    private TripRole role;
    private long totalPaid;
    private long totalShare;
    private long confirmedSent;
    private long confirmedReceived;
    private long netBalance;
}

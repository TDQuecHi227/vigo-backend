package com.vigo_be.modules.finance.dto.response;

import java.time.Instant;

import com.vigo_be.modules.finance.model.Settlement;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class SettlementResponse {

    private String id;
    private String tripId;
    private String fromMemberId;
    private String fromMemberName;
    private String toMemberId;
    private String toMemberName;
    private String createdBy;
    private long amount;
    private Settlement.SettlementStatus status;
    private boolean requiresManualResolution;
    private String note;
    private Instant createAt;
    private Instant confirmAt;
    private Instant updatedAt;
}

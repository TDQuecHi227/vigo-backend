package com.vigo_be.modules.finance.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SuggestedTransferResponse {

    private String fromUserId;
    private String fromUserName;
    private String toUserId;
    private String toUserName;
    private long amount;
    private boolean requiresManualResolution;
}

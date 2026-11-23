package com.vigo_be.modules.interaction.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ConfirmVoteResponse {
    private final VoteResponse vote;
    private final ConfirmedItemResponse item;
}

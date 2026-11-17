package com.vigo_be.modules.interaction.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Kết quả nội bộ cho controller chọn 201 hoặc 200; body API vẫn là VoteResponse. */
@Getter
@AllArgsConstructor
public class AddVoteOptionResult {

    private final VoteResponse vote;
    private final boolean createdVote;
}

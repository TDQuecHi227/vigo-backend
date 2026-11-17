package com.vigo_be.modules.interaction.dto.response;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.interaction.model.Vote;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VoteResponse {

    private String id;
    private String tripId;
    private String itemId;
    private String createdByUserId;
    private Vote.VoteStatus status;
    private Vote.ResolutionState resolutionState;
    private Vote.CloseReason closeReason;
    private long version;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;
    private String rootVoteId;
    private String parentVoteId;
    private int roundNumber;
    private Long runoffDurationSeconds;
    private boolean tieBreakUsed;
    private boolean noBallotRetryUsed;
    private boolean reconfirmationRequired;
    private String selectedOptionId;
    private String nextVoteId;
    private List<VoteOptionResponse> options;
    private int totalBallots;
    private String myOptionId;
    private VoteNextAction nextAction;
}

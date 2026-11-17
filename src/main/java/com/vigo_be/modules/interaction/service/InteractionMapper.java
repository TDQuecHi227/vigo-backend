package com.vigo_be.modules.interaction.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vigo_be.modules.interaction.dto.response.CommentResponse;
import com.vigo_be.modules.interaction.dto.response.VoteNextAction;
import com.vigo_be.modules.interaction.dto.response.VoteOptionResponse;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.user.model.User;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

@Component
public class InteractionMapper {

    public CommentResponse toCommentResponse(Comment comment, TripMember authorMembership, User author) {
        long version = InteractionValidation.requireStoredVersion(comment.getVersion());

        // memberId khác userId. Kiểm tra quan hệ trước khi đưa tên tác giả ra response.
        if (authorMembership == null || author == null
                || !sameId(comment.getMemberId(), authorMembership.getId())
                || !sameId(comment.getTripId(), authorMembership.getTripId())
                || !sameId(authorMembership.getUserId(), author.getId())) {
            throw InteractionException.dataNotReady();
        }

        CommentResponse response = new CommentResponse();
        response.setId(requiredId(comment.getId()));
        response.setTripId(requiredId(comment.getTripId()));
        response.setItemId(requiredId(comment.getItemId()));
        response.setMemberId(requiredId(comment.getMemberId()));
        response.setAuthorUserId(requiredId(author.getId()));
        response.setDisplayName(author.getDisplayName());
        response.setContent(comment.getContent());
        response.setVersion(version);
        response.setCreatedAt(comment.getCreatedAt());
        response.setUpdatedAt(comment.getUpdatedAt());
        return response;
    }

    /**
     * Service cung cấp phiếu còn hợp lệ theo membership hiện hành và nextAction đã tính.
     * Mapper không đọc DB, không tự coi tất cả ballots lưu trong document là hợp lệ.
     */
    public VoteResponse toVoteResponse(Vote vote, Vote rootVote, List<VoteBallot> eligibleBallots,
                                       ObjectId actorUserId, VoteNextAction nextAction, ObjectId nextVoteId) {
        long version = InteractionValidation.requireStoredVersion(vote.getVersion());
        requireVoteMetadata(vote, rootVote);

        if (eligibleBallots == null || nextAction == null) {
            throw InteractionException.dataNotReady();
        }

        Map<ObjectId, Integer> voteCounts = countEligibleBallots(vote.getOptions(), eligibleBallots);
        List<VoteOptionResponse> options = new ArrayList<>();

        for (VoteOption option : vote.getOptions()) {
            VoteOptionResponse optionResponse = new VoteOptionResponse();
            optionResponse.setId(requiredId(option.getId()));
            optionResponse.setPlaceId(requiredId(option.getPlaceId()));
            optionResponse.setVoteCount(voteCounts.get(option.getId()));
            options.add(optionResponse);
        }

        VoteResponse response = new VoteResponse();
        response.setId(requiredId(vote.getId()));
        response.setTripId(requiredId(vote.getTripId()));
        response.setItemId(requiredId(vote.getItemId()));
        response.setCreatedByUserId(requiredId(vote.getCreatedByUserId()));
        response.setStatus(vote.getStatus());
        response.setResolutionState(vote.getResolutionState());
        response.setCloseReason(vote.getCloseReason());
        response.setVersion(version);
        response.setExpiresAt(vote.getExpiresAt());
        response.setCreatedAt(vote.getCreatedAt());
        response.setUpdatedAt(vote.getUpdatedAt());
        response.setRootVoteId(requiredId(vote.getRootVoteId()));
        response.setParentVoteId(optionalId(vote.getParentVoteId()));
        response.setRoundNumber(vote.getRoundNumber());
        response.setRunoffDurationSeconds(rootVote.getRunoffDurationSeconds());
        response.setTieBreakUsed(rootVote.getTieBreakUsed());
        response.setNoBallotRetryUsed(rootVote.getNoBallotRetryUsed());
        response.setReconfirmationRequired(rootVote.getReconfirmationRequired());
        response.setSelectedOptionId(optionalId(vote.getSelectedOptionId()));
        response.setNextVoteId(optionalId(nextVoteId));
        response.setOptions(options);
        response.setTotalBallots(eligibleBallots.size());
        response.setMyOptionId(findActorOption(eligibleBallots, actorUserId));
        response.setNextAction(nextAction);
        return response;
    }

    private void requireVoteMetadata(Vote vote, Vote rootVote) {
        if (rootVote == null || vote.getStatus() == null || vote.getResolutionState() == null
                || vote.getRoundNumber() == null || vote.getRoundNumber() < 1 || vote.getRoundNumber() > 2
                || !sameId(vote.getRootVoteId(), rootVote.getId())
                || !sameId(rootVote.getId(), rootVote.getRootVoteId())
                || !sameId(vote.getTripId(), rootVote.getTripId())
                || !sameId(vote.getItemId(), rootVote.getItemId())
                || rootVote.getRoundNumber() == null || rootVote.getRoundNumber() != 1
                || rootVote.getTieBreakUsed() == null || rootVote.getNoBallotRetryUsed() == null
                || rootVote.getReconfirmationRequired() == null) {
            throw InteractionException.dataNotReady();
        }

        InteractionValidation.requireStoredVersion(rootVote.getVersion());
    }

    private Map<ObjectId, Integer> countEligibleBallots(List<VoteOption> options, List<VoteBallot> eligibleBallots) {
        if (options == null || options.isEmpty()) {
            throw InteractionException.dataNotReady();
        }

        Map<ObjectId, Integer> voteCounts = new HashMap<>();
        Set<ObjectId> selectedPlaces = new HashSet<>();

        for (VoteOption option : options) {
            if (option == null || option.getId() == null || option.getPlaceId() == null
                    || voteCounts.containsKey(option.getId()) || !selectedPlaces.add(option.getPlaceId())) {
                throw InteractionException.dataNotReady();
            }

            voteCounts.put(option.getId(), 0);
        }

        Set<ObjectId> voters = new HashSet<>();

        for (VoteBallot ballot : eligibleBallots) {
            if (ballot == null || ballot.getUserId() == null || !voters.add(ballot.getUserId())
                    || !voteCounts.containsKey(ballot.getOptionId())) {
                throw InteractionException.dataNotReady();
            }

            int currentCount = voteCounts.get(ballot.getOptionId());
            voteCounts.put(ballot.getOptionId(), currentCount + 1);
        }

        return voteCounts;
    }

    private String findActorOption(List<VoteBallot> eligibleBallots, ObjectId actorUserId) {
        for (VoteBallot ballot : eligibleBallots) {
            if (sameId(ballot.getUserId(), actorUserId)) {
                return requiredId(ballot.getOptionId());
            }
        }

        return null;
    }

    private boolean sameId(ObjectId firstId, ObjectId secondId) {
        return firstId != null && firstId.equals(secondId);
    }

    private String requiredId(ObjectId id) {
        if (id == null) {
            throw InteractionException.dataNotReady();
        }

        return id.toHexString();
    }

    private String optionalId(ObjectId id) {
        if (id == null) {
            return null;
        }

        return id.toHexString();
    }
}

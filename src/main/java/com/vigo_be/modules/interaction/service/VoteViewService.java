package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vigo_be.modules.interaction.dto.response.VoteNextAction;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoteViewService {

    private final VoteRepository votes;
    private final TripMemberRepository members;
    private final InteractionMapper mapper;

    public Vote rootFor(Vote vote) {
        if (vote.getRootVoteId() == null) {
            throw InteractionException.dataNotReady();
        }
        if (vote.getRootVoteId().equals(vote.getId())) {
            return vote;
        }
        return votes.findByIdAndTripId(vote.getRootVoteId(), vote.getTripId())
                .orElseThrow(InteractionException::dataNotReady);
    }

    public VoteResponse toResponse(Vote vote, Vote root, ObjectId actorId, Instant now) {
        return responseWithVoters(vote, root, actorId, now, eligibleVoters(vote.getTripId()));
    }

    public List<VoteBallot> eligibleBallots(Vote vote) {
        return filteredBallots(vote, eligibleVoters(vote.getTripId()));
    }

    public List<VoteResponse> toHistoryResponses(List<Vote> history, ObjectId actorId, Instant now) {
        if (history.isEmpty()) {
            return List.of();
        }
        Set<ObjectId> voters = eligibleVoters(history.getFirst().getTripId());
        Map<ObjectId, Vote> byId = new HashMap<>();
        for (Vote vote : history) {
            byId.put(vote.getId(), vote);
        }

        List<VoteResponse> responses = new ArrayList<>();
        for (Vote vote : history) {
            Vote root = byId.get(vote.getRootVoteId());
            if (root == null) {
                throw InteractionException.dataNotReady();
            }
            responses.add(responseWithVoters(vote, root, actorId, now, voters));
        }
        return responses;
    }

    private VoteResponse responseWithVoters(Vote vote, Vote root, ObjectId actorId, Instant now, Set<ObjectId> voters) {
        if (vote.getExpiresAt() == null || vote.getBallots() == null || vote.getOptions() == null
                || root == null || root.getCurrentCycle() == null || root.getActiveVoteId() == null) {
            throw InteractionException.dataNotReady();
        }
        List<VoteBallot> eligibleBallots = filteredBallots(vote, voters);
        VoteNextAction nextAction = VoteNextAction.NONE;
        ObjectId nextVoteId = null;

        boolean effectivelyOpen = vote.getStatus() == Vote.VoteStatus.OPEN
                && vote.getResolutionState() == Vote.ResolutionState.PENDING && vote.getExpiresAt().isAfter(now);
        if (effectivelyOpen) {
            nextAction = VoteNextAction.VOTING;
        } else if (vote.getResolutionState() == Vote.ResolutionState.PENDING) {
            // GET không tự đóng/chuyển vòng; job hoặc API close sẽ ghi trạng thái thật.
            nextAction = VoteNextAction.AWAITING_RESOLUTION;
            if (vote.getStatus() == Vote.VoteStatus.CLOSED || Boolean.TRUE.equals(root.getReconfirmationRequired())) {
                nextAction = VoteReconfirmationRules.nextAction(root, eligibleBallots);
                if (eligibleBallots.isEmpty() && vote.getCloseReason() == Vote.CloseReason.MANUAL
                        && Boolean.TRUE.equals(vote.getClosedWithoutBallots())) {
                    nextAction = VoteNextAction.ORGANIZER_CHOOSE_OR_CANCEL;
                }
            }
        } else if (vote.getResolutionState() == Vote.ResolutionState.SUPERSEDED) {
            if (root.getActiveVoteId() == null || root.getActiveVoteId().equals(vote.getId())) {
                throw InteractionException.dataNotReady();
            }
            nextAction = VoteNextAction.FOLLOW_RUNOFF;
            nextVoteId = root.getActiveVoteId();
        }

        VoteResponse response = mapper.toVoteResponse(vote, root, eligibleBallots, actorId, nextAction, nextVoteId);
        if (vote.getStatus() == Vote.VoteStatus.OPEN && !vote.getExpiresAt().isAfter(now)) {
            response.setStatus(Vote.VoteStatus.CLOSED);
            response.setCloseReason(Vote.CloseReason.DEADLINE);
        }
        return response;
    }

    private Set<ObjectId> eligibleVoters(ObjectId tripId) {
        Set<ObjectId> voters = new HashSet<>();
        for (TripMember member : members.findByTripId(tripId)) {
            if (!tripId.equals(member.getTripId()) || member.getUserId() == null || member.getRole() == null) {
                throw InteractionException.dataNotReady();
            }
            if (member.getRole() == TripMember.TripRole.ORGANIZER || member.getRole() == TripMember.TripRole.MEMBER) {
                voters.add(member.getUserId());
            }
        }
        return voters;
    }

    private List<VoteBallot> filteredBallots(Vote vote, Set<ObjectId> eligibleVoters) {
        Set<ObjectId> optionIds = new HashSet<>();
        for (VoteOption option : vote.getOptions()) {
            if (option == null || option.getId() == null || !optionIds.add(option.getId())) {
                throw InteractionException.dataNotReady();
            }
        }

        Set<ObjectId> storedVoters = new HashSet<>();
        List<VoteBallot> eligibleBallots = new ArrayList<>();
        for (VoteBallot ballot : vote.getBallots()) {
            if (ballot == null || ballot.getUserId() == null || !storedVoters.add(ballot.getUserId())
                    || !optionIds.contains(ballot.getOptionId())) {
                throw InteractionException.dataNotReady();
            }
            if (eligibleVoters.contains(ballot.getUserId())) {
                eligibleBallots.add(ballot);
            }
        }
        return eligibleBallots;
    }
}

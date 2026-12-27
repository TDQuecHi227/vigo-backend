package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.interaction.dto.response.VoteNextAction;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.user.model.User;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InteractionMapperTest {

    private final InteractionMapper mapper = new InteractionMapper();

    @Test
    void mapsCommentOnlyWhenAuthorMembershipAndUserMatch() {
        ObjectId tripId = new ObjectId("64b0000000000000000000b1");
        ObjectId itemId = new ObjectId("64b0000000000000000000b2");
        ObjectId memberId = new ObjectId("64b0000000000000000000b3");
        ObjectId userId = new ObjectId("64b0000000000000000000b4");
        Comment comment = new Comment();
        comment.setId(new ObjectId("64b0000000000000000000b5"));
        comment.setTripId(tripId);
        comment.setItemId(itemId);
        comment.setMemberId(memberId);
        comment.setContent("Good spot");
        comment.setVersion(3L);
        TripMember membership = new TripMember();
        membership.setId(memberId);
        membership.setTripId(tripId);
        membership.setUserId(userId);
        User author = new User();
        author.setId(userId);
        author.setDisplayName("Vu");

        var response = mapper.toCommentResponse(comment, membership, author);

        assertEquals("Good spot", response.getContent());
        assertEquals("Vu", response.getDisplayName());
        assertEquals(memberId.toHexString(), response.getMemberId());
        assertEquals(userId.toHexString(), response.getAuthorUserId());
        assertEquals(3L, response.getVersion());
    }

    @Test
    void mapsVoteCountsAndActorChoiceFromEligibleBallots() {
        ObjectId voteId = new ObjectId("64b0000000000000000000b6");
        ObjectId tripId = new ObjectId("64b0000000000000000000b1");
        ObjectId itemId = new ObjectId("64b0000000000000000000b2");
        ObjectId actorId = new ObjectId("64b0000000000000000000b4");
        ObjectId optionId = new ObjectId("64b0000000000000000000b7");
        Vote vote = vote(voteId, tripId, itemId);
        VoteOption option = new VoteOption();
        option.setId(optionId);
        option.setPlaceId(new ObjectId("64b0000000000000000000b8"));
        vote.setOptions(List.of(option));
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(actorId);
        ballot.setOptionId(optionId);

        var response = mapper.toVoteResponse(vote, vote, List.of(ballot), actorId,
                VoteNextAction.VOTING, null);

        assertEquals(1, response.getTotalBallots());
        assertEquals(optionId.toHexString(), response.getMyOptionId());
        assertEquals(1, response.getOptions().get(0).getVoteCount());
        assertEquals(VoteNextAction.VOTING, response.getNextAction());
        assertNull(response.getNextVoteId());
    }

    @Test
    void rejectsDuplicateBallotsInsteadOfProducingInflatedVoteCounts() {
        ObjectId voteId = new ObjectId("64b0000000000000000000b6");
        ObjectId tripId = new ObjectId("64b0000000000000000000b1");
        ObjectId itemId = new ObjectId("64b0000000000000000000b2");
        ObjectId actorId = new ObjectId("64b0000000000000000000b4");
        ObjectId optionId = new ObjectId("64b0000000000000000000b7");
        Vote vote = vote(voteId, tripId, itemId);
        VoteOption option = new VoteOption();
        option.setId(optionId);
        option.setPlaceId(new ObjectId("64b0000000000000000000b8"));
        vote.setOptions(List.of(option));
        VoteBallot first = ballot(actorId, optionId);
        VoteBallot duplicate = ballot(actorId, optionId);

        assertThrows(InteractionException.class, () -> mapper.toVoteResponse(vote, vote,
                List.of(first, duplicate), actorId, VoteNextAction.VOTING, null));
    }

    private Vote vote(ObjectId voteId, ObjectId tripId, ObjectId itemId) {
        Vote vote = new Vote();
        vote.setId(voteId);
        vote.setTripId(tripId);
        vote.setItemId(itemId);
        vote.setCreatedByUserId(new ObjectId("64b0000000000000000000b4"));
        vote.setVersion(1L);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(Instant.now().plusSeconds(3600));
        vote.setRootVoteId(voteId);
        vote.setRoundNumber(1);
        vote.setTieBreakUsed(false);
        vote.setNoBallotRetryUsed(false);
        vote.setReconfirmationRequired(false);
        return vote;
    }

    private VoteBallot ballot(ObjectId actorId, ObjectId optionId) {
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(actorId);
        ballot.setOptionId(optionId);
        return ballot;
    }
}

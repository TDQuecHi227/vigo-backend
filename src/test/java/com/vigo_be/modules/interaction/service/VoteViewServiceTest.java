package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.dto.response.VoteNextAction;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class VoteViewServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b0000000000000000000d1");
    private static final ObjectId OPTION_ID = new ObjectId("64b0000000000000000000d2");
    private static final ObjectId ORGANIZER_ID = new ObjectId("64b0000000000000000000d3");
    private static final ObjectId VIEWER_ID = new ObjectId("64b0000000000000000000d4");

    @Mock private VoteRepository votes;
    @Mock private TripMemberRepository members;
    @Mock private InteractionMapper mapper;

    @Test
    void onlyCountsBallotsFromCurrentOrganizerAndMembers() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        when(members.findByTripId(TRIP_ID)).thenReturn(List.of(
                membership(ORGANIZER_ID, TripMember.TripRole.ORGANIZER),
                membership(VIEWER_ID, TripMember.TripRole.VIEWER)));
        Vote vote = vote(List.of(ballot(ORGANIZER_ID), ballot(VIEWER_ID)));

        List<VoteBallot> eligibleBallots = service.eligibleBallots(vote);

        assertEquals(1, eligibleBallots.size());
        assertEquals(ORGANIZER_ID, eligibleBallots.getFirst().getUserId());
    }

    @Test
    void rejectsDuplicateBallotsForOneUserAsCorruptStoredData() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        when(members.findByTripId(TRIP_ID)).thenReturn(List.of(
                membership(ORGANIZER_ID, TripMember.TripRole.ORGANIZER)));
        Vote vote = vote(List.of(ballot(ORGANIZER_ID), ballot(ORGANIZER_ID)));

        assertThrows(InteractionException.class, () -> service.eligibleBallots(vote));
    }

    @Test
    void returnsVoteItselfAsRootWhenIdsMatchAndReportsMissingRootAsInvalidData() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        Vote root = vote(List.of());
        root.setId(OPTION_ID);
        root.setRootVoteId(OPTION_ID);
        assertEquals(root, service.rootFor(root));

        Vote child = vote(List.of());
        child.setRootVoteId(new ObjectId("64b0000000000000000000d5"));
        when(votes.findByIdAndTripId(child.getRootVoteId(), TRIP_ID)).thenReturn(Optional.empty());
        assertThrows(InteractionException.class, () -> service.rootFor(child));
    }

    @Test
    void presentsAnUnexpiredOpenVoteAsReadyForVoting() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        ObjectId voteId = new ObjectId("64b0000000000000000000d8");
        Vote vote = completeVote(voteId);
        VoteResponse mapped = new VoteResponse();
        mapped.setNextAction(VoteNextAction.VOTING);
        when(members.findByTripId(TRIP_ID)).thenReturn(List.of(membership(ORGANIZER_ID, TripMember.TripRole.ORGANIZER)));
        when(mapper.toVoteResponse(eq(vote), eq(vote), eq(List.of()), eq(ORGANIZER_ID),
                eq(VoteNextAction.VOTING), eq(null))).thenReturn(mapped);

        VoteResponse response = service.toResponse(vote, vote, ORGANIZER_ID, Instant.now());

        assertEquals(VoteNextAction.VOTING, response.getNextAction());
    }

    @Test
    void marksExpiredOpenVoteClosedInResponseWithoutChangingStoredVote() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        ObjectId voteId = new ObjectId("64b0000000000000000000d8");
        Vote vote = completeVote(voteId);
        vote.setExpiresAt(Instant.now().minusSeconds(1));
        VoteResponse mapped = new VoteResponse();
        mapped.setStatus(Vote.VoteStatus.OPEN);
        when(members.findByTripId(TRIP_ID)).thenReturn(List.of());
        when(mapper.toVoteResponse(eq(vote), eq(vote), eq(List.of()), eq(ORGANIZER_ID),
                eq(VoteNextAction.AWAITING_RESOLUTION), eq(null))).thenReturn(mapped);

        VoteResponse response = service.toResponse(vote, vote, ORGANIZER_ID, Instant.now());

        assertEquals(Vote.VoteStatus.CLOSED, response.getStatus());
        assertEquals(Vote.CloseReason.DEADLINE, response.getCloseReason());
        assertEquals(Vote.VoteStatus.OPEN, vote.getStatus());
    }

    @Test
    void pointsSupersededVoteToItsActiveRunoff() {
        VoteViewService service = new VoteViewService(votes, members, mapper);
        ObjectId rootId = new ObjectId("64b0000000000000000000d8");
        ObjectId runoffId = new ObjectId("64b0000000000000000000d9");
        Vote root = completeVote(rootId);
        root.setActiveVoteId(runoffId);
        Vote previousRound = completeVote(rootId);
        previousRound.setId(new ObjectId("64b0000000000000000000d5"));
        previousRound.setRootVoteId(rootId);
        previousRound.setStatus(Vote.VoteStatus.CLOSED);
        previousRound.setResolutionState(Vote.ResolutionState.SUPERSEDED);
        VoteResponse mapped = new VoteResponse();
        when(members.findByTripId(TRIP_ID)).thenReturn(List.of());
        when(mapper.toVoteResponse(eq(previousRound), eq(root), eq(List.of()), eq(ORGANIZER_ID),
                eq(VoteNextAction.FOLLOW_RUNOFF), eq(runoffId))).thenReturn(mapped);

        VoteResponse response = service.toResponse(previousRound, root, ORGANIZER_ID, Instant.now());

        assertEquals(mapped, response);
    }

    private Vote vote(List<VoteBallot> ballots) {
        Vote vote = new Vote();
        vote.setId(new ObjectId("64b0000000000000000000d6"));
        vote.setTripId(TRIP_ID);
        VoteOption option = new VoteOption();
        option.setId(OPTION_ID);
        option.setPlaceId(new ObjectId("64b0000000000000000000d7"));
        vote.setOptions(List.of(option));
        vote.setBallots(ballots);
        return vote;
    }

    private Vote completeVote(ObjectId id) {
        Vote vote = vote(List.of());
        vote.setId(id);
        vote.setRootVoteId(id);
        vote.setActiveVoteId(id);
        vote.setCurrentCycle(true);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(Instant.now().plusSeconds(600));
        return vote;
    }

    private VoteBallot ballot(ObjectId userId) {
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(userId);
        ballot.setOptionId(OPTION_ID);
        return ballot;
    }

    private TripMember membership(ObjectId userId, TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setTripId(TRIP_ID);
        member.setUserId(userId);
        member.setRole(role);
        return member;
    }
}

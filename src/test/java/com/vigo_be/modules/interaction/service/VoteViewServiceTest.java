package com.vigo_be.modules.interaction.service;

import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.interaction.exception.InteractionException;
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

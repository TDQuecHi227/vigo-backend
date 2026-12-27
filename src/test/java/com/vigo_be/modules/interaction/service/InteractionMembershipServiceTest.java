package com.vigo_be.modules.interaction.service;

import java.util.List;
import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripStreamLifecycle;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.VoteMembershipWriteRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InteractionMembershipServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b000000000000000000091");
    private static final ObjectId MEMBER_ID = new ObjectId("64b000000000000000000092");
    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000093");
    private static final ObjectId ITEM_ID = new ObjectId("64b000000000000000000094");

    @Mock private CommentRepository comments;
    @Mock private VoteRepository votes;
    @Mock private VoteMembershipWriteRepository voteWrites;
    @Mock private TripMemberRepository members;
    @Mock private InteractionWriteSupport writes;
    @Mock private TripEventPublisher events;
    @Mock private TripStreamLifecycle streams;
    @Mock private VoteLifecycleService lifecycle;
    @InjectMocks private InteractionMembershipService service;

    @Test
    void memberLeavingDeletesCommentsClosesStreamAndReconcilesVotes() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        Comment comment = new Comment();
        comment.setItemId(ITEM_ID);
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(comments.findByTripIdAndMemberId(TRIP_ID, MEMBER_ID)).thenReturn(List.of(comment));
        when(votes.findByTripId(TRIP_ID)).thenReturn(List.of());
        when(writes.collaborationVersion(TRIP_ID)).thenReturn(7L);

        service.memberLeft(TRIP_ID, MEMBER_ID, USER_ID);

        verify(writes).requireIds(TRIP_ID, MEMBER_ID, USER_ID);
        verify(writes).acquire(TRIP_ID);
        verify(comments).deleteByTripIdAndMemberId(TRIP_ID, MEMBER_ID);
        verify(streams).closeUserAfterCommit(TRIP_ID, USER_ID);
        verify(lifecycle).reconcileAfterMembershipChange(TRIP_ID);
        verify(events).publishAfterCommit(any());
    }

    @Test
    void becomingViewerKeepsCommentsAndStreamOpenButReconcilesVotes() {
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member(TripMember.TripRole.VIEWER)));
        when(votes.findByTripId(TRIP_ID)).thenReturn(List.of());
        when(writes.collaborationVersion(TRIP_ID)).thenReturn(8L);

        service.memberBecameViewer(TRIP_ID, MEMBER_ID, USER_ID);

        verify(comments, never()).findByTripIdAndMemberId(TRIP_ID, MEMBER_ID);
        verify(comments, never()).deleteByTripIdAndMemberId(TRIP_ID, MEMBER_ID);
        verifyNoInteractions(streams);
        verify(lifecycle).reconcileAfterMembershipChange(TRIP_ID);
        verify(events).publishAfterCommit(any());
    }

    @Test
    void rejectsRoleChangeHookBeforeReadingVotesIfMembershipIsNotViewer() {
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member(TripMember.TripRole.MEMBER)));

        assertThrows(InteractionException.class,
                () -> service.memberBecameViewer(TRIP_ID, MEMBER_ID, USER_ID));

        verifyNoInteractions(comments, votes, voteWrites, events, streams, lifecycle);
    }

    @Test
    void revokingBallotFromConfirmedCurrentVoteRequiresReconfirmation() {
        Vote vote = confirmedVoteWithBallot();
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member(TripMember.TripRole.VIEWER)));
        when(votes.findByTripId(TRIP_ID)).thenReturn(List.of(vote));
        when(voteWrites.applyRevocation(org.mockito.ArgumentMatchers.eq(vote), org.mockito.ArgumentMatchers.eq(2L),
                any(java.time.Instant.class))).thenReturn(vote);
        when(writes.collaborationVersion(TRIP_ID)).thenReturn(9L);

        service.memberBecameViewer(TRIP_ID, MEMBER_ID, USER_ID);

        assertEquals(List.of(), vote.getBallots());
        assertEquals(true, vote.getReconfirmationRequired());
        assertEquals(Vote.VoteStatus.CLOSED, vote.getStatus());
        assertEquals(Vote.ResolutionState.PENDING, vote.getResolutionState());
        verify(voteWrites).applyRevocation(org.mockito.ArgumentMatchers.eq(vote), org.mockito.ArgumentMatchers.eq(2L),
                any(java.time.Instant.class));
        verify(events, times(2)).publishAfterCommit(any());
    }

    @Test
    void rejectsMembershipHookWhenStoredMemberBelongsToAnotherTrip() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        member.setTripId(new ObjectId("64b000000000000000000099"));
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));

        assertThrows(InteractionException.class, () -> service.memberLeft(TRIP_ID, MEMBER_ID, USER_ID));

        verifyNoInteractions(comments, votes, voteWrites, events, streams, lifecycle);
    }

    private Vote confirmedVoteWithBallot() {
        Vote vote = new Vote();
        ObjectId voteId = new ObjectId("64b000000000000000000095");
        vote.setId(voteId);
        vote.setTripId(TRIP_ID);
        vote.setItemId(ITEM_ID);
        vote.setRootVoteId(voteId);
        vote.setActiveVoteId(voteId);
        vote.setVersion(2L);
        vote.setCurrentCycle(true);
        vote.setTieBreakUsed(false);
        vote.setNoBallotRetryUsed(false);
        vote.setReconfirmationRequired(false);
        vote.setStatus(Vote.VoteStatus.CLOSED);
        vote.setResolutionState(Vote.ResolutionState.CONFIRMED);
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(USER_ID);
        ballot.setOptionId(new ObjectId("64b000000000000000000096"));
        vote.setBallots(List.of(ballot));
        return vote;
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setId(MEMBER_ID);
        member.setTripId(TRIP_ID);
        member.setUserId(USER_ID);
        member.setRole(role);
        return member;
    }
}

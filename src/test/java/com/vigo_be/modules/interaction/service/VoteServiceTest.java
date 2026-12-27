package com.vigo_be.modules.interaction.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.AddVoteOptionRequest;
import com.vigo_be.modules.interaction.dto.request.CastBallotRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.response.AddVoteOptionResult;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.trip.model.TripMember;
import org.bson.types.ObjectId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.repository.VoteWriteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VoteServiceTest {

    private static final String TRIP_ID = "64b000000000000000000081";
    private static final String ITEM_ID = "64b000000000000000000082";
    private static final String USER_ID = "64b000000000000000000083";
    private static final String PLACE_ID = "64b000000000000000000084";
    private static final String VOTE_ID = "64b000000000000000000085";
    private static final String OPTION_ID = "64b000000000000000000086";

    @Mock private VoteRepository votes;
    @Mock private VoteWriteRepository writes;
    @Mock private VoteAccessService access;
    @Mock private VoteViewService views;
    @Mock private VoteRequestService requests;
    @Mock private TripEventPublisher events;
    @InjectMocks private VoteService service;

    @Test
    void rejectsInvalidTripIdBeforeListingOrCheckingAccess() {
        assertThrows(InteractionException.class,
                () -> service.listVotes("bad-trip", "64b000000000000000000081", "64b000000000000000000082"));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }

    @Test
    void rejectsMalformedPlaceIdBeforeWritingVoteOption() {
        AddVoteOptionRequest request = new AddVoteOptionRequest();
        request.setPlaceId("not-an-object-id");

        assertThrows(InteractionException.class, () -> service.addOption(
                "64b000000000000000000081", "64b000000000000000000082",
                "64b000000000000000000083", "request-key", request));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }

    @Test
    void rejectsMalformedActorBeforeCastingBallot() {
        CastBallotRequest request = new CastBallotRequest();
        request.setOptionId("64b000000000000000000084");

        assertThrows(InteractionException.class, () -> service.castBallot(
                "64b000000000000000000081", "64b000000000000000000082", "bad-user", request));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }

    @Test
    void returnsVoteHistoryAfterReadAccessChecks() {
        Vote vote = vote();
        VoteResponse expected = new VoteResponse();
        when(votes.findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID)))
                .thenReturn(List.of(vote));
        when(views.toHistoryResponses(eq(List.of(vote)), eq(new ObjectId(USER_ID)), any(Instant.class)))
                .thenReturn(List.of(expected));

        var result = service.listVotes(TRIP_ID, ITEM_ID, USER_ID);

        assertEquals(List.of(expected), result);
        verify(access).requireMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID));
        verify(access).requireReadableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID));
    }

    @Test
    void returnsSingleVoteAfterCheckingMembershipAndItemAccess() {
        Vote vote = vote();
        VoteResponse expected = new VoteResponse();
        when(votes.findByIdAndTripId(new ObjectId(VOTE_ID), new ObjectId(TRIP_ID))).thenReturn(Optional.of(vote));
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(new ObjectId(USER_ID)), any(Instant.class))).thenReturn(expected);

        VoteResponse response = service.getVote(TRIP_ID, VOTE_ID, USER_ID);

        assertEquals(expected, response);
        verify(access).requireMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID));
        verify(access).requireReadableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID));
    }

    @Test
    void createsFirstVoteAndStoresItsIdempotencyResult() {
        AddVoteOptionRequest request = new AddVoteOptionRequest();
        request.setPlaceId(PLACE_ID);
        request.setExpiresAt(Instant.now().plusSeconds(3600));
        request.setRunoffDurationSeconds(600L);
        VoteResponse expectedVote = new VoteResponse();
        InteractionItem item = new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L);
        when(requests.requestId(new ObjectId(USER_ID), new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), "request-key"))
                .thenReturn("request-hash");
        when(requests.payloadHash(request)).thenReturn("payload-hash");
        when(access.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(item);
        when(requests.findReplay(eq("request-hash"), eq("payload-hash"), any(Instant.class))).thenReturn(null);
        when(votes.findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID)))
                .thenReturn(List.of());
        when(views.toResponse(any(Vote.class), any(Vote.class), eq(new ObjectId(USER_ID)), any(Instant.class)))
                .thenReturn(expectedVote);

        AddVoteOptionResult result = service.addOption(TRIP_ID, ITEM_ID, USER_ID, "request-key", request);

        assertEquals(true, result.isCreatedVote());
        assertEquals(expectedVote, result.getVote());
        var voteCaptor = org.mockito.ArgumentCaptor.forClass(Vote.class);
        verify(votes).insert(voteCaptor.capture());
        Vote inserted = voteCaptor.getValue();
        assertEquals(Vote.VoteStatus.OPEN, inserted.getStatus());
        assertEquals(Vote.ResolutionState.PENDING, inserted.getResolutionState());
        assertEquals(inserted.getId(), inserted.getRootVoteId());
        assertEquals(1, inserted.getOptions().size());
        verify(access).requireSelectedPlace(new ObjectId(PLACE_ID));
        verify(requests).saveResult(eq("request-hash"), eq("payload-hash"), eq(new ObjectId(USER_ID)),
                eq(new ObjectId(TRIP_ID)), eq(new ObjectId(ITEM_ID)), any(AddVoteOptionResult.class), any(Instant.class));
        verify(events).publishAfterCommit(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void castsBallotAndWritesNewBallotList() {
        Vote vote = vote();
        VoteOption option = new VoteOption();
        option.setId(new ObjectId(OPTION_ID));
        option.setPlaceId(new ObjectId(PLACE_ID));
        vote.setOptions(List.of(option));
        Vote updated = vote();
        updated.setVersion(2L);
        updated.setOptions(List.of(option));
        VoteResponse expected = new VoteResponse();
        CastBallotRequest request = new CastBallotRequest();
        request.setOptionId(OPTION_ID);
        request.setExpectedVersion(1L);
        when(access.requireWritableMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(member());
        when(votes.findByIdAndTripId(new ObjectId(VOTE_ID), new ObjectId(TRIP_ID))).thenReturn(Optional.of(vote));
        when(access.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(new ObjectId(USER_ID)), any(Instant.class))).thenReturn(expected);
        when(writes.replaceBallots(eq(vote), eq(1L), any(), any(Instant.class))).thenReturn(updated);
        when(views.toResponse(eq(updated), eq(updated), eq(new ObjectId(USER_ID)), any(Instant.class))).thenReturn(expected);

        VoteResponse response = service.castBallot(TRIP_ID, VOTE_ID, USER_ID, request);

        assertEquals(expected, response);
        var ballotsCaptor = org.mockito.ArgumentCaptor.forClass((Class<List<VoteBallot>>) (Class<?>) List.class);
        verify(writes).replaceBallots(eq(vote), eq(1L), ballotsCaptor.capture(), any(Instant.class));
        assertEquals(1, ballotsCaptor.getValue().size());
        assertEquals(new ObjectId(USER_ID), ballotsCaptor.getValue().get(0).getUserId());
        assertEquals(new ObjectId(OPTION_ID), ballotsCaptor.getValue().get(0).getOptionId());
        verify(events).publishAfterCommit(any());
    }

    @Test
    void updatesDeadlineAndPublishesVoteChange() {
        Vote vote = vote();
        Instant newDeadline = Instant.now().plusSeconds(7200);
        Vote updated = vote();
        updated.setExpiresAt(newDeadline);
        updated.setVersion(2L);
        VoteResponse oldResponse = new VoteResponse();
        VoteResponse updatedResponse = new VoteResponse();
        when(access.requireWritableMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID))).thenReturn(member());
        when(votes.findByIdAndTripId(new ObjectId(VOTE_ID), new ObjectId(TRIP_ID))).thenReturn(Optional.of(vote));
        when(access.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(new ObjectId(USER_ID)), any(Instant.class)))
                .thenReturn(oldResponse);
        when(writes.updateDeadline(eq(vote), eq(1L), eq(newDeadline), any(Instant.class))).thenReturn(updated);
        when(views.toResponse(eq(updated), eq(updated), eq(new ObjectId(USER_ID)), any(Instant.class)))
                .thenReturn(updatedResponse);
        VoteDeadlineRequest request = new VoteDeadlineRequest();
        request.setExpectedVersion(1L);
        request.setExpiresAt(newDeadline);

        VoteResponse response = service.updateDeadline(TRIP_ID, VOTE_ID, USER_ID, request);

        assertEquals(updatedResponse, response);
        verify(writes).updateDeadline(eq(vote), eq(1L), eq(newDeadline), any(Instant.class));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void leavesDeadlineUnchangedWhenRequestedDeadlineAlreadyMatches() {
        Vote vote = vote();
        VoteResponse response = new VoteResponse();
        when(access.requireWritableMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID))).thenReturn(member());
        when(votes.findByIdAndTripId(new ObjectId(VOTE_ID), new ObjectId(TRIP_ID))).thenReturn(Optional.of(vote));
        when(access.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(new ObjectId(USER_ID)), any(Instant.class))).thenReturn(response);
        VoteDeadlineRequest request = new VoteDeadlineRequest();
        request.setExpectedVersion(1L);
        request.setExpiresAt(vote.getExpiresAt());

        VoteResponse result = service.updateDeadline(TRIP_ID, VOTE_ID, USER_ID, request);

        assertEquals(response, result);
        verify(writes, never()).updateDeadline(any(Vote.class), anyLong(), any(Instant.class), any(Instant.class));
        verify(events, never()).publishAfterCommit(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void withdrawsExistingBallotAndPublishesUpdatedVote() {
        Vote vote = vote();
        VoteBallot existingBallot = new VoteBallot();
        existingBallot.setUserId(new ObjectId(USER_ID));
        existingBallot.setOptionId(new ObjectId(OPTION_ID));
        vote.setBallots(List.of(existingBallot));
        Vote updated = vote();
        updated.setVersion(2L);
        when(access.requireWritableMember(new ObjectId(TRIP_ID), new ObjectId(USER_ID))).thenReturn(member());
        when(votes.findByIdAndTripId(new ObjectId(VOTE_ID), new ObjectId(TRIP_ID))).thenReturn(Optional.of(vote));
        when(access.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(new ObjectId(USER_ID)), any(Instant.class)))
                .thenReturn(new VoteResponse());
        when(writes.replaceBallots(eq(vote), eq(1L), any(), any(Instant.class))).thenReturn(updated);

        service.withdrawBallot(TRIP_ID, VOTE_ID, USER_ID, 1L);

        var ballotsCaptor = org.mockito.ArgumentCaptor.forClass((Class<List<VoteBallot>>) (Class<?>) List.class);
        verify(writes).replaceBallots(eq(vote), eq(1L), ballotsCaptor.capture(), any(Instant.class));
        assertEquals(List.of(), ballotsCaptor.getValue());
        verify(events).publishAfterCommit(any());
    }

    private Vote vote() {
        Vote vote = new Vote();
        ObjectId voteId = new ObjectId(VOTE_ID);
        vote.setId(voteId);
        vote.setTripId(new ObjectId(TRIP_ID));
        vote.setItemId(new ObjectId(ITEM_ID));
        vote.setCreatedByUserId(new ObjectId(USER_ID));
        vote.setVersion(1L);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(Instant.now().plusSeconds(3600));
        vote.setRootVoteId(voteId);
        vote.setActiveVoteId(voteId);
        vote.setCurrentCycle(true);
        vote.setOptions(List.of());
        vote.setBallots(List.of());
        return vote;
    }

    private TripMember member() {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b000000000000000000087"));
        member.setTripId(new ObjectId(TRIP_ID));
        member.setUserId(new ObjectId(USER_ID));
        member.setRole(TripMember.TripRole.MEMBER);
        return member;
    }
}

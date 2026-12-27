package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.VoteVersionRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.request.ConfirmVoteRequest;
import com.vigo_be.modules.interaction.dto.response.ConfirmVoteResponse;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.interaction.repository.VoteLifecycleWriteRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VoteLifecycleServiceTest {

    private static final String TRIP_ID = "64b0000000000000000000b1";
    private static final String VOTE_ID = "64b0000000000000000000b2";
    private static final String ITEM_ID = "64b0000000000000000000b3";
    private static final String ACTOR_ID = "64b0000000000000000000b4";

    @Mock private VoteRepository votes;
    @Mock private VoteLifecycleWriteRepository writes;
    @Mock private VoteAccessService access;
    @Mock private VoteViewService views;
    @Mock private VoteRequestService requests;
    @Mock private TripEventPublisher events;
    @InjectMocks private VoteLifecycleService service;

    @Test
    void rejectsInvalidTripIdBeforeReadingOrWritingVote() {
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        assertThrows(InteractionException.class,
                () -> service.close("bad-trip", "64b0000000000000000000b1",
                        "64b0000000000000000000b2", "idempotency-key", request));

        verifyNoInteractions(votes, writes, access, views, events);
    }

    @Test
    void rejectsMissingExpectedVersionBeforeAccessOrVoteLookup() {
        VoteVersionRequest request = new VoteVersionRequest();

        assertThrows(InteractionException.class,
                () -> service.close("64b0000000000000000000b1", "64b0000000000000000000b2",
                        "64b0000000000000000000b3", "idempotency-key", request));

        verifyNoInteractions(votes, writes, access, views, events);
    }

    @Test
    void closesVoteWithoutBallotsAndStoresTheSuccessfulRequest() {
        Vote vote = vote();
        VoteResponse response = new VoteResponse();
        stubClosePreparation(vote, response);
        when(views.eligibleBallots(vote)).thenReturn(List.of());
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        VoteResponse result = service.close(TRIP_ID, VOTE_ID, ACTOR_ID, "close-key", request);

        assertEquals(response, result);
        assertEquals(Vote.VoteStatus.CLOSED, vote.getStatus());
        assertEquals(Vote.CloseReason.MANUAL, vote.getCloseReason());
        assertEquals(true, vote.getClosedWithoutBallots());
        verify(writes).save(eq(vote), any(Instant.class));
        verify(requests).saveStored(any(), any(Instant.class));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void closesVoteWithOneLeaderWithoutCreatingRunoff() {
        Vote vote = vote();
        ObjectId optionId = new ObjectId("64b0000000000000000000bc");
        vote.setOptions(List.of(option(optionId, "64b0000000000000000000bd")));
        VoteBallot ballot = ballot("64b0000000000000000000be", optionId);
        VoteResponse response = new VoteResponse();
        stubClosePreparation(vote, response);
        when(views.eligibleBallots(vote)).thenReturn(List.of(ballot));
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        VoteResponse result = service.close(TRIP_ID, VOTE_ID, ACTOR_ID, "close-key", request);

        assertEquals(response, result);
        assertEquals(Vote.VoteStatus.CLOSED, vote.getStatus());
        assertEquals(Vote.ResolutionState.PENDING, vote.getResolutionState());
        verify(votes, org.mockito.Mockito.never()).insert(any(Vote.class));
    }

    @Test
    void reopensDeadlineClosedVoteWithNoEligibleBallotsOnce() {
        Vote vote = vote();
        vote.setStatus(Vote.VoteStatus.CLOSED);
        vote.setCloseReason(Vote.CloseReason.DEADLINE);
        vote.setClosedWithoutBallots(false);
        VoteResponse response = new VoteResponse();
        Instant expiresAt = Instant.now().plusSeconds(600);
        stubLifecyclePreparation(vote, response, "reopen", "payload-hash");
        when(requests.fingerprint(1L, expiresAt)).thenReturn("payload-hash");
        when(views.eligibleBallots(vote)).thenReturn(List.of());
        VoteDeadlineRequest request = new VoteDeadlineRequest();
        request.setExpectedVersion(1L);
        request.setExpiresAt(expiresAt);

        VoteResponse result = service.reopen(TRIP_ID, VOTE_ID, ACTOR_ID, "reopen-key", request);

        assertEquals(response, result);
        assertEquals(Vote.VoteStatus.OPEN, vote.getStatus());
        assertEquals(expiresAt, vote.getExpiresAt());
        assertEquals(true, vote.getNoBallotRetryUsed());
        verify(writes).save(eq(vote), any(Instant.class));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void createsRunoffVoteWhenClosingRoundWithTiedBallots() {
        Vote vote = vote();
        ObjectId firstOptionId = new ObjectId("64b0000000000000000000b5");
        ObjectId secondOptionId = new ObjectId("64b0000000000000000000b6");
        vote.setCreatedAt(Instant.now().minusSeconds(900));
        vote.setRunoffDurationSeconds(600L);
        vote.setOptions(List.of(option(firstOptionId, "64b0000000000000000000b7"),
                option(secondOptionId, "64b0000000000000000000b8")));
        VoteBallot first = ballot("64b0000000000000000000b9", firstOptionId);
        VoteBallot second = ballot("64b0000000000000000000ba", secondOptionId);
        VoteResponse response = new VoteResponse();
        stubClosePreparation(vote, response);
        when(views.eligibleBallots(vote)).thenReturn(List.of(first, second));
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        VoteResponse result = service.close(TRIP_ID, VOTE_ID, ACTOR_ID, "close-key", request);

        assertEquals(response, result);
        assertEquals(Vote.ResolutionState.SUPERSEDED, vote.getResolutionState());
        assertEquals(true, vote.getTieBreakUsed());
        assertEquals(1, vote.getRoundNumber());
        var runoffCaptor = org.mockito.ArgumentCaptor.forClass(Vote.class);
        verify(votes).insert(runoffCaptor.capture());
        assertEquals(vote.getId(), runoffCaptor.getValue().getRootVoteId());
        assertEquals(2, runoffCaptor.getValue().getRoundNumber());
        assertEquals(2, runoffCaptor.getValue().getOptions().size());
        verify(events, org.mockito.Mockito.times(3)).publishAfterCommit(any());
    }

    @Test
    void confirmsLeadingOptionAndPersistsTheSelectedPlace() {
        Vote vote = vote();
        vote.setStatus(Vote.VoteStatus.CLOSED);
        vote.setCloseReason(Vote.CloseReason.MANUAL);
        ObjectId optionId = new ObjectId("64b0000000000000000000b5");
        ObjectId placeId = new ObjectId("64b0000000000000000000b7");
        VoteOption option = option(optionId, placeId.toHexString());
        vote.setOptions(List.of(option));
        VoteBallot ballot = ballot(ACTOR_ID, optionId);
        VoteResponse response = new VoteResponse();
        ObjectId tripId = new ObjectId(TRIP_ID);
        ObjectId voteId = new ObjectId(VOTE_ID);
        ObjectId itemId = new ObjectId(ITEM_ID);
        ObjectId actorId = new ObjectId(ACTOR_ID);
        stubLifecyclePreparation(vote, response, "confirm", "payload-hash");
        when(requests.fingerprint(1L, 1L, optionId)).thenReturn("payload-hash");
        when(views.eligibleBallots(vote)).thenReturn(List.of(ballot));
        when(access.confirmPlace(tripId, itemId, actorId, placeId, 1L))
                .thenReturn(new InteractionItem(tripId, itemId, placeId, 2L));
        ConfirmVoteRequest request = new ConfirmVoteRequest();
        request.setExpectedVersion(1L);
        request.setExpectedItemVersion(1L);
        request.setOptionId(optionId.toHexString());

        ConfirmVoteResponse result = service.confirm(TRIP_ID, VOTE_ID, ACTOR_ID, "confirm-key", request);

        assertEquals(response, result.getVote());
        assertEquals(placeId.toHexString(), result.getItem().getPlaceId());
        assertEquals(Vote.ResolutionState.CONFIRMED, vote.getResolutionState());
        assertEquals(optionId, vote.getSelectedOptionId());
        verify(access).requireSelectedPlace(placeId);
        verify(writes).save(eq(vote), any(Instant.class));
        verify(requests).saveStored(any(), any(Instant.class));
    }

    @Test
    void cancelsManuallyClosedVoteThatNeverReceivedBallots() {
        Vote vote = vote();
        vote.setStatus(Vote.VoteStatus.CLOSED);
        vote.setCloseReason(Vote.CloseReason.MANUAL);
        vote.setClosedWithoutBallots(true);
        VoteResponse response = new VoteResponse();
        stubClosePreparation(vote, response);
        when(views.eligibleBallots(vote)).thenReturn(List.of());
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        VoteResponse result = service.cancel(TRIP_ID, VOTE_ID, ACTOR_ID, "close-key", request);

        assertEquals(response, result);
        assertEquals(Vote.ResolutionState.CANCELLED, vote.getResolutionState());
        assertEquals(false, vote.getCurrentCycle());
        verify(writes).save(eq(vote), any(Instant.class));
        verify(events).publishAfterCommit(any());
    }

    private void stubLifecyclePreparation(Vote vote, VoteResponse response, String action, String payloadHash) {
        ObjectId tripId = new ObjectId(TRIP_ID);
        ObjectId voteId = new ObjectId(VOTE_ID);
        ObjectId actorId = new ObjectId(ACTOR_ID);
        when(requests.requestId(eq(actorId), anyString(), eq(action + "-key"))).thenReturn("request-id");
        when(access.requireWritableMember(tripId, actorId)).thenReturn(member());
        when(access.requireWritableItem(eq(tripId), eq(new ObjectId(ITEM_ID)), eq(actorId)))
                .thenReturn(new InteractionItem(tripId, new ObjectId(ITEM_ID), null, 1L));
        when(votes.findByIdAndTripId(voteId, tripId)).thenReturn(Optional.of(vote));
        when(requests.findStored(eq("request-id"), eq(payloadHash), any(Instant.class))).thenReturn(null);
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(actorId), any(Instant.class))).thenReturn(response);
    }

    private void stubClosePreparation(Vote vote, VoteResponse response) {
        ObjectId tripId = new ObjectId(TRIP_ID);
        ObjectId voteId = new ObjectId(VOTE_ID);
        ObjectId actorId = new ObjectId(ACTOR_ID);
        when(requests.fingerprint(1L)).thenReturn("payload-hash");
        when(requests.requestId(eq(actorId), anyString(), eq("close-key"))).thenReturn("request-id");
        when(access.requireWritableMember(tripId, actorId)).thenReturn(member());
        when(access.requireWritableItem(eq(tripId), eq(new ObjectId(ITEM_ID)), eq(actorId)))
                .thenReturn(new InteractionItem(tripId, new ObjectId(ITEM_ID), null, 1L));
        when(votes.findByIdAndTripId(voteId, tripId)).thenReturn(Optional.of(vote));
        when(requests.findStored(eq("request-id"), eq("payload-hash"), any(Instant.class))).thenReturn(null);
        when(views.rootFor(vote)).thenReturn(vote);
        when(views.toResponse(eq(vote), eq(vote), eq(actorId), any(Instant.class))).thenReturn(response);
    }

    private Vote vote() {
        ObjectId voteId = new ObjectId(VOTE_ID);
        Vote vote = new Vote();
        vote.setId(voteId);
        vote.setTripId(new ObjectId(TRIP_ID));
        vote.setItemId(new ObjectId(ITEM_ID));
        vote.setCreatedByUserId(new ObjectId(ACTOR_ID));
        vote.setVersion(1L);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(Instant.now().plusSeconds(900));
        vote.setRootVoteId(voteId);
        vote.setRoundNumber(1);
        vote.setRunoffDurationSeconds(600L);
        vote.setTieBreakUsed(false);
        vote.setNoBallotRetryUsed(false);
        vote.setCurrentCycle(true);
        vote.setActiveVoteId(voteId);
        vote.setReconfirmationRequired(false);
        vote.setOptions(List.of());
        vote.setBallots(List.of());
        return vote;
    }

    private VoteOption option(ObjectId optionId, String placeId) {
        VoteOption option = new VoteOption();
        option.setId(optionId);
        option.setPlaceId(new ObjectId(placeId));
        return option;
    }

    private VoteBallot ballot(String userId, ObjectId optionId) {
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(new ObjectId(userId));
        ballot.setOptionId(optionId);
        return ballot;
    }

    private TripMember member() {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b0000000000000000000bb"));
        member.setTripId(new ObjectId(TRIP_ID));
        member.setUserId(new ObjectId(ACTOR_ID));
        member.setRole(TripMember.TripRole.ORGANIZER);
        return member;
    }
}

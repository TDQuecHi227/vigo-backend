package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.AddVoteOptionRequest;
import com.vigo_be.modules.interaction.dto.request.CastBallotRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.response.AddVoteOptionResult;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.repository.VoteWriteRepository;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.trip.model.TripMember;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VoteService {

    private final VoteRepository votes;
    private final VoteWriteRepository voteWrites;
    private final VoteAccessService access;
    private final VoteViewService views;
    private final VoteRequestService requests;
    private final TripEventPublisher events;

    public List<VoteResponse> listVotes(String tripId, String itemId, String actorUserId) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedItemId = InteractionValidation.parseId(itemId, "itemId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        access.requireMember(parsedTripId, actorId);
        access.requireReadableItem(parsedTripId, parsedItemId, actorId);
        List<Vote> history = votes.findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(parsedTripId, parsedItemId);
        return views.toHistoryResponses(history, actorId, Instant.now());
    }

    public VoteResponse getVote(String tripId, String voteId, String actorUserId) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedVoteId = InteractionValidation.parseId(voteId, "voteId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        access.requireMember(parsedTripId, actorId);
        Vote vote = requireVote(parsedTripId, parsedVoteId);
        access.requireReadableItem(parsedTripId, vote.getItemId(), actorId);
        return views.toResponse(vote, views.rootFor(vote), actorId, Instant.now());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public AddVoteOptionResult addOption(String tripId, String itemId, String actorUserId,
                                         String idempotencyKey, AddVoteOptionRequest request) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedItemId = InteractionValidation.parseId(itemId, "itemId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        ObjectId placeId = InteractionValidation.parseId(request.getPlaceId(), "placeId");
        String requestId = requests.requestId(actorId, parsedTripId, parsedItemId, idempotencyKey);
        String payloadHash = requests.payloadHash(request);

        // Replay cũng phải còn quyền và item còn tồn tại; không bỏ kiểm tra vì có key cũ.
        access.requireWritableMember(parsedTripId, actorId);
        access.requireWritableItem(parsedTripId, parsedItemId, actorId);
        AddVoteOptionResult replay = requests.findReplay(requestId, payloadHash, Instant.now());
        if (replay != null) {
            ObjectId replayVoteId = InteractionValidation.parseId(replay.getVote().getId(), "voteId");
            Vote replayVote = requireVote(parsedTripId, replayVoteId);
            if (!parsedItemId.equals(replayVote.getItemId())) {
                throw InteractionException.dataNotReady();
            }
            return replay;
        }

        access.acquireGuard(parsedTripId);
        access.requireWritableMember(parsedTripId, actorId);
        InteractionItem item = access.requireWritableItem(parsedTripId, parsedItemId, actorId);
        access.requireSelectedPlace(placeId);
        List<Vote> history = votes.findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(parsedTripId, parsedItemId);
        AddVoteOptionResult result;
        if (history.isEmpty()) {
            result = createFirstVote(parsedTripId, parsedItemId, actorId, item, placeId, request, null);
        } else {
            Vote currentVote = currentVote(history);
            if (currentVote == null) {
                result = createFirstVote(parsedTripId, parsedItemId, actorId, item, placeId, request, null);
            } else if (currentVote.getResolutionState() != Vote.ResolutionState.PENDING && item.getPlaceId() == null) {
                Vote previousRoot = views.rootFor(currentVote);
                previousRoot.setCurrentCycle(false);
                previousRoot.setUpdatedAt(Instant.now());
                votes.save(previousRoot);
                result = createFirstVote(parsedTripId, parsedItemId, actorId, item, placeId, request, previousRoot.getId());
            } else {
                result = addToOpenVote(currentVote, actorId, placeId, request);
            }
        }

        // Nếu lưu key thất bại, transaction cũng rollback thao tác Vote và event chưa được gửi.
        requests.saveResult(requestId, payloadHash, actorId, parsedTripId, parsedItemId, result, Instant.now());
        return result;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse castBallot(String tripId, String voteId, String actorUserId, CastBallotRequest request) {
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        ObjectId optionId = InteractionValidation.parseId(request.getOptionId(), "optionId");
        WriteContext context = requireWritableVote(tripId, voteId, actorId, request.getExpectedVersion());
        Vote vote = context.getVote();
        requireOption(vote, optionId);

        List<VoteBallot> ballots = new ArrayList<>();
        for (VoteBallot ballot : vote.getBallots()) {
            if (actorId.equals(ballot.getUserId())) {
                if (optionId.equals(ballot.getOptionId())) {
                    requireOpen(vote, Instant.now());
                    return context.getResponse();
                }
            } else {
                ballots.add(ballot);
            }
        }

        Instant now = Instant.now();
        requireOpen(vote, now);
        VoteBallot ballot = new VoteBallot();
        ballot.setUserId(actorId);
        ballot.setOptionId(optionId);
        ballot.setVoteAt(now);
        ballots.add(ballot);
        Vote updated = requireUpdated(voteWrites.replaceBallots(vote, request.getExpectedVersion(), ballots, now));
        VoteResponse response = views.toResponse(updated, updatedRoot(updated, context.getRoot()), actorId, now);
        publishVoteEvent(updated, TripEvent.Action.BALLOT_CHANGED, actorId);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void withdrawBallot(String tripId, String voteId, String actorUserId, Long expectedVersion) {
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        WriteContext context = requireWritableVote(tripId, voteId, actorId, expectedVersion);
        Vote vote = context.getVote();
        List<VoteBallot> ballots = new ArrayList<>();
        boolean removed = false;
        for (VoteBallot ballot : vote.getBallots()) {
            if (actorId.equals(ballot.getUserId())) {
                removed = true;
            } else {
                ballots.add(ballot);
            }
        }
        if (!removed) {
            requireOpen(vote, Instant.now());
            return;
        }
        Instant now = Instant.now();
        requireOpen(vote, now);
        Vote updated = requireUpdated(voteWrites.replaceBallots(vote, expectedVersion, ballots, now));
        publishVoteEvent(updated, TripEvent.Action.BALLOT_WITHDRAWN, actorId);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse updateDeadline(String tripId, String voteId, String actorUserId, VoteDeadlineRequest request) {
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        WriteContext context = requireWritableVote(tripId, voteId, actorId, request.getExpectedVersion());
        Vote vote = context.getVote();
        if (context.getMember().getRole() != TripMember.TripRole.ORGANIZER
                && !actorId.equals(vote.getCreatedByUserId())) {
            throw InteractionException.forbidden();
        }

        Instant now = Instant.now();
        requireOpen(vote, now);
        requireFutureDeadline(request.getExpiresAt(), now);
        if (request.getExpiresAt().equals(vote.getExpiresAt())) {
            return context.getResponse();
        }

        Vote updated = requireUpdated(voteWrites.updateDeadline(vote, request.getExpectedVersion(), request.getExpiresAt(), now));
        VoteResponse response = views.toResponse(updated, updatedRoot(updated, context.getRoot()), actorId, now);
        publishVoteEvent(updated, TripEvent.Action.DEADLINE_CHANGED, actorId);
        return response;
    }

    private AddVoteOptionResult createFirstVote(ObjectId tripId, ObjectId itemId, ObjectId actorId,
                                               InteractionItem item, ObjectId placeId, AddVoteOptionRequest request,
                                               ObjectId previousRootVoteId) {
        if (item.getPlaceId() != null) {
            throw invalidVoteAction();
        }
        if (request.getExpectedVersion() != null) {
            throw InteractionException.invalidInput("Không gửi expectedVersion khi khởi tạo Vote đầu tiên.");
        }
        Instant now = Instant.now();
        requireFutureDeadline(request.getExpiresAt(), now);
        if (request.getRunoffDurationSeconds() != null && request.getRunoffDurationSeconds() < 1) {
            throw InteractionException.invalidInput("runoffDurationSeconds phải là số giây nguyên dương.");
        }

        ObjectId voteId = new ObjectId();
        Vote vote = new Vote();
        vote.setId(voteId);
        vote.setTripId(tripId);
        vote.setItemId(itemId);
        vote.setCreatedByUserId(actorId);
        vote.setVersion(1L);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(request.getExpiresAt());
        vote.setCreatedAt(now);
        vote.setUpdatedAt(now);
        vote.setRootVoteId(voteId);
        vote.setRoundNumber(1);
        vote.setRunoffDurationSeconds(request.getRunoffDurationSeconds());
        vote.setTieBreakUsed(false);
        vote.setNoBallotRetryUsed(false);
        vote.setActiveVoteId(voteId);
        vote.setCurrentCycle(true);
        vote.setPreviousRootVoteId(previousRootVoteId);
        vote.setReconfirmationRequired(false);
        vote.setOptions(List.of(newOption(placeId)));
        vote.setBallots(List.of());

        VoteResponse response = views.toResponse(vote, vote, actorId, now);
        votes.insert(vote);
        publishVoteEvent(vote, TripEvent.Action.OPTION_ADDED, actorId);
        return new AddVoteOptionResult(response, true);
    }

    private AddVoteOptionResult addToOpenVote(Vote vote, ObjectId actorId, ObjectId placeId, AddVoteOptionRequest request) {
        Vote root = views.rootFor(vote);
        requireCurrentRound(vote, root);
        Instant now = Instant.now();
        requireOpen(vote, now);
        InteractionValidation.requireMatchingVersion(vote.getVersion(), request.getExpectedVersion());
        if (request.getExpiresAt() != null || request.getRunoffDurationSeconds() != null) {
            throw InteractionException.invalidInput("Thêm option không được sửa deadline hoặc thời lượng vòng phụ.");
        }

        VoteResponse currentResponse = views.toResponse(vote, root, actorId, now);
        for (VoteOption option : vote.getOptions()) {
            if (placeId.equals(option.getPlaceId())) {
                return new AddVoteOptionResult(currentResponse, false);
            }
        }
        Vote updated = requireUpdated(voteWrites.addOption(vote, request.getExpectedVersion(), newOption(placeId), now));
        VoteResponse response = views.toResponse(updated, updatedRoot(updated, root), actorId, now);
        publishVoteEvent(updated, TripEvent.Action.OPTION_ADDED, actorId);
        return new AddVoteOptionResult(response, false);
    }

    private WriteContext requireWritableVote(String tripId, String voteId, ObjectId actorId, Long expectedVersion) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedVoteId = InteractionValidation.parseId(voteId, "voteId");
        InteractionValidation.requireExpectedVersion(expectedVersion);
        access.requireWritableMember(parsedTripId, actorId);
        access.acquireGuard(parsedTripId);
        TripMember member = access.requireWritableMember(parsedTripId, actorId);
        Vote vote = requireVote(parsedTripId, parsedVoteId);
        access.requireWritableItem(parsedTripId, vote.getItemId(), actorId);
        Vote root = views.rootFor(vote);
        requireCurrentRound(vote, root);
        Instant now = Instant.now();
        requireOpen(vote, now);
        InteractionValidation.requireMatchingVersion(vote.getVersion(), expectedVersion);
        VoteResponse response = views.toResponse(vote, root, actorId, now);
        return new WriteContext(vote, root, member, response);
    }

    private Vote currentVote(List<Vote> history) {
        Vote root = null;
        int pendingCount = 0;
        for (Vote vote : history) {
            InteractionValidation.requireStoredVersion(vote.getVersion());
            if (vote.getResolutionState() == null || vote.getRootVoteId() == null) {
                throw InteractionException.dataNotReady();
            }
            if (vote.getResolutionState() == Vote.ResolutionState.PENDING) {
                pendingCount++;
                if (pendingCount > 1) {
                    throw InteractionException.dataNotReady();
                }
            }
            if (vote.getId().equals(vote.getRootVoteId()) && vote.getCurrentCycle() == null) {
                throw InteractionException.dataNotReady();
            }
            if (Boolean.TRUE.equals(vote.getCurrentCycle())) {
                if (root != null || !vote.getId().equals(vote.getRootVoteId())) {
                    throw InteractionException.dataNotReady();
                }
                root = vote;
            }
        }
        if (root == null) {
            if (pendingCount != 0) {
                throw InteractionException.dataNotReady();
            }
            return null;
        }
        for (Vote vote : history) {
            if (vote.getId().equals(root.getActiveVoteId())) {
                return vote;
            }
        }
        throw InteractionException.dataNotReady();
    }

    private void requireCurrentRound(Vote vote, Vote root) {
        if (root.getCurrentCycle() == null || root.getActiveVoteId() == null) {
            throw InteractionException.dataNotReady();
        }
        if (!root.getCurrentCycle() || !vote.getId().equals(root.getActiveVoteId())) {
            throw InteractionException.voteClosed();
        }
    }

    private void requireOpen(Vote vote, Instant now) {
        if (vote.getExpiresAt() == null || vote.getStatus() == null || vote.getResolutionState() == null) {
            throw InteractionException.dataNotReady();
        }
        if (vote.getStatus() != Vote.VoteStatus.OPEN || vote.getResolutionState() != Vote.ResolutionState.PENDING
                || !vote.getExpiresAt().isAfter(now)) {
            throw InteractionException.voteClosed();
        }
    }

    private void requireFutureDeadline(Instant deadline, Instant now) {
        if (deadline == null || !deadline.isAfter(now)) {
            throw InteractionException.invalidInput("expiresAt phải nằm trong tương lai.");
        }
    }

    private Vote requireVote(ObjectId tripId, ObjectId voteId) {
        return votes.findByIdAndTripId(voteId, tripId).orElseThrow(InteractionException::voteNotFound);
    }

    private Vote requireUpdated(Vote updated) {
        if (updated == null) {
            throw InteractionException.versionConflict();
        }
        return updated;
    }

    private Vote updatedRoot(Vote updated, Vote root) {
        if (updated.getId().equals(root.getId())) {
            return updated;
        }
        return root;
    }

    private VoteOption newOption(ObjectId placeId) {
        VoteOption option = new VoteOption();
        option.setId(new ObjectId());
        option.setPlaceId(placeId);
        return option;
    }

    private void requireOption(Vote vote, ObjectId optionId) {
        for (VoteOption option : vote.getOptions()) {
            if (optionId.equals(option.getId())) {
                return;
            }
        }
        throw InteractionException.optionNotEligible();
    }

    private InteractionException invalidVoteAction() {
        return new InteractionException(HttpStatus.CONFLICT, "INVALID_VOTE_ACTION",
                "Hoạt động đã có địa điểm. Organizer cần mở chu kỳ Vote chọn lại.");
    }

    private void publishVoteEvent(Vote vote, TripEvent.Action action, ObjectId actorId) {
        TripEvent event = new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.VOTE_UPDATED,
                vote.getTripId().toHexString(), vote.getId().toHexString(), vote.getItemId().toHexString(),
                action, vote.getVersion(), Instant.now(), List.of(), List.of(vote.getItemId().toHexString()),
                List.of(), null, actorId.toHexString());
        events.publishAfterCommit(event);
    }

    @Getter
    @AllArgsConstructor
    private static class WriteContext {
        private final Vote vote;
        private final Vote root;
        private final TripMember member;
        private final VoteResponse response;
    }
}

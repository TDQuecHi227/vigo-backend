package com.vigo_be.modules.interaction.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.ConfirmVoteRequest;
import com.vigo_be.modules.interaction.dto.request.CreateVoteRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.request.VoteVersionRequest;
import com.vigo_be.modules.interaction.dto.response.ConfirmedItemResponse;
import com.vigo_be.modules.interaction.dto.response.ConfirmVoteResponse;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.VoteRequest;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import com.vigo_be.modules.interaction.repository.VoteLifecycleWriteRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.trip.model.TripMember;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

@Service
@RequiredArgsConstructor
public class VoteLifecycleService {
    private final VoteRepository votes;
    private final VoteLifecycleWriteRepository writes;
    private final VoteAccessService access;
    private final VoteViewService views;
    private final VoteRequestService requests;
    private final TripEventPublisher events;

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse close(String tripId, String voteId, String actorId, String key, VoteVersionRequest request) {
        Decision decision = prepare(tripId, voteId, actorId, key, "close", request.getExpectedVersion(),
                requests.fingerprint(request.getExpectedVersion()), false);
        if (decision.replay != null) {
            return decision.replay.getResponse();
        }
        requirePending(decision.vote);
        if (decision.vote.getStatus() == Vote.VoteStatus.OPEN) {
            closeRound(decision.vote, decision.root, Instant.now(), decision.actor);
        } else {
            settleTie(decision.vote, decision.root, Instant.now());
        }
        return remember(decision, null).getResponse();
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse reopen(String tripId, String voteId, String actorId, String key, VoteDeadlineRequest request) {
        Decision decision = prepare(tripId, voteId, actorId, key, "reopen", request.getExpectedVersion(),
                requests.fingerprint(request.getExpectedVersion(), request.getExpiresAt()), false);
        if (decision.replay != null) {
            return decision.replay.getResponse();
        }
        Vote vote = decision.vote;
        requireClosedPending(vote);
        // A manual close that originally had ballots can lose them later through
        // revocation.
        // It follows the shared no-ballot retry rule; only an original zero-ballot
        // manual close bypasses it.
        List<VoteBallot> ballots = views.eligibleBallots(vote);
        if (canCancel(vote, ballots) || !ballots.isEmpty()
                || Boolean.TRUE.equals(decision.root.getNoBallotRetryUsed())) {
            throw invalidAction();
        }
        requireFuture(request.getExpiresAt());
        decision.root.setNoBallotRetryUsed(true);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setCloseReason(null);
        vote.setClosedWithoutBallots(null);
        vote.setExpiresAt(request.getExpiresAt());
        saveRoundAndRoot(vote, decision.root, Instant.now());
        publish(vote, TripEvent.Action.REOPENED, decision.actor);
        return remember(decision, null).getResponse();
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ConfirmVoteResponse confirm(String tripId, String voteId, String actorId, String key,
            ConfirmVoteRequest request) {
        ObjectId optionId = InteractionValidation.parseId(request.getOptionId(), "optionId");
        InteractionValidation.requireExpectedVersion(request.getExpectedItemVersion());
        Decision decision = prepare(tripId, voteId, actorId, key, "confirm", request.getExpectedVersion(),
                requests.fingerprint(request.getExpectedVersion(), request.getExpectedItemVersion(), optionId), true);
        if (decision.replay != null) {
            if (decision.replay.getConfirmedItem() == null) {
                throw InteractionException.dataNotReady();
            }
            return new ConfirmVoteResponse(decision.replay.getResponse(), decision.replay.getConfirmedItem());
        }
        Vote vote = decision.vote;
        requireClosedPending(vote);
        VoteOption selected = option(vote, optionId);
        List<VoteBallot> ballots = views.eligibleBallots(vote);
        List<ObjectId> leaders = leaders(vote, ballots);
        if (ballots.isEmpty()) {
            if (!canCancel(vote, ballots) && !Boolean.TRUE.equals(decision.root.getNoBallotRetryUsed())) {
                throw invalidAction();
            }
        } else if (!leaders.contains(optionId)
                || (leaders.size() > 1 && !Boolean.TRUE.equals(decision.root.getTieBreakUsed()))) {
            throw InteractionException.optionNotEligible();
        }
        access.requireSelectedPlace(selected.getPlaceId());
        InteractionItem item = access.confirmPlace(vote.getTripId(), vote.getItemId(), decision.actor,
                selected.getPlaceId(), request.getExpectedItemVersion());
        if (!selected.getPlaceId().equals(item.getPlaceId()) || item.getVersion() <= request.getExpectedItemVersion()) {
            throw InteractionException.dataNotReady();
        }
        vote.setResolutionState(Vote.ResolutionState.CONFIRMED);
        vote.setSelectedOptionId(optionId);
        decision.root.setReconfirmationRequired(false);
        saveRoundAndRoot(vote, decision.root, Instant.now());
        publish(vote, TripEvent.Action.CONFIRMED, decision.actor);
        ConfirmedItemResponse confirmedItem = new ConfirmedItemResponse(item);
        VoteRequest stored = remember(decision, confirmedItem);
        return new ConfirmVoteResponse(stored.getResponse(), confirmedItem);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse cancel(String tripId, String voteId, String actorId, String key, VoteVersionRequest request) {
        Decision decision = prepare(tripId, voteId, actorId, key, "cancel", request.getExpectedVersion(),
                requests.fingerprint(request.getExpectedVersion()), false);
        if (decision.replay != null) {
            return decision.replay.getResponse();
        }
        Vote vote = decision.vote;
        requireClosedPending(vote);
        if (!canCancel(vote, views.eligibleBallots(vote))) {
            throw invalidAction();
        }
        vote.setResolutionState(Vote.ResolutionState.CANCELLED);
        decision.root.setCurrentCycle(false);
        decision.root.setResolutionState(Vote.ResolutionState.CANCELLED);
        saveRoundAndRoot(vote, decision.root, Instant.now());
        // Cancelling a replacement never writes the item's placeId.
        if (decision.root.getPreviousRootVoteId() != null) {
            Vote previous = requireVote(vote.getTripId(), decision.root.getPreviousRootVoteId());
            previous.setCurrentCycle(true);
            Vote previousRound = previous;
            if (!previous.getId().equals(previous.getActiveVoteId())) {
                previousRound = requireVote(vote.getTripId(), previous.getActiveVoteId());
            }
            if (Boolean.TRUE.equals(previous.getReconfirmationRequired())) {
                previousRound.setResolutionState(Vote.ResolutionState.PENDING);
                previousRound.setStatus(Vote.VoteStatus.CLOSED);
                previousRound.setCloseReason(Vote.CloseReason.DEADLINE);
                previousRound.setClosedWithoutBallots(false);
                previousRound.setSelectedOptionId(null);
            }
            saveRoundAndRoot(previousRound, previous, Instant.now());
            settleTie(previousRound, previous, Instant.now());
            publish(previousRound, TripEvent.Action.RESULTS_RECALCULATED, decision.actor);
        }
        publish(vote, TripEvent.Action.CANCELLED, decision.actor);
        return remember(decision, null).getResponse();
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public VoteResponse createReplacement(String tripId, String itemId, String actorId, String key,
            CreateVoteRequest request) {
        ObjectId trip = InteractionValidation.parseId(tripId, "tripId");
        ObjectId item = InteractionValidation.parseId(itemId, "itemId");
        ObjectId actor = InteractionValidation.parseId(actorId, "actorUserId");
        InteractionValidation.requireExpectedVersion(request.getExpectedItemVersion());
        if (request.getPlaceIds() == null || request.getPlaceIds().isEmpty()) {
            throw InteractionException.invalidInput("Phải chọn ít nhất một địa điểm.");
        }
        List<ObjectId> places = new ArrayList<>();
        Set<ObjectId> unique = new HashSet<>();
        for (String placeId : request.getPlaceIds()) {
            ObjectId place = InteractionValidation.parseId(placeId, "placeId");
            if (unique.add(place)) {
                places.add(place);
            }
        }
        String requestId = requests.requestId(actor, "/trips/" + trip + "/items/" + item + "/votes", key);
        String payloadHash = requests.fingerprint(places, request.getExpiresAt(), request.getRunoffDurationSeconds(),
                request.getExpectedItemVersion());
        access.requireOrganizer(trip, actor);
        access.requireWritableItem(trip, item, actor);
        VoteRequest replay = requests.findStored(requestId, payloadHash, Instant.now());
        if (replay != null) {
            Vote replayVote = requireVote(trip, InteractionValidation.parseId(replay.getResponse().getId(), "voteId"));
            if (!item.equals(replayVote.getItemId())) {
                throw InteractionException.dataNotReady();
            }
            return replay.getResponse();
        }
        access.acquireGuard(trip);
        access.requireOrganizer(trip, actor);
        InteractionItem snapshot = access.requireWritableItem(trip, item, actor);
        InteractionValidation.requireMatchingVersion(snapshot.getVersion(), request.getExpectedItemVersion());
        requireFuture(request.getExpiresAt());
        if (request.getRunoffDurationSeconds() != null && request.getRunoffDurationSeconds() < 1) {
            throw InteractionException.invalidInput("runoffDurationSeconds phải là số giây nguyên dương.");
        }
        Vote previous = null;
        for (Vote stored : votes.findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(trip, item)) {
            InteractionValidation.requireStoredVersion(stored.getVersion());
            if (stored.getResolutionState() == Vote.ResolutionState.PENDING) {
                throw invalidAction();
            }
            if (stored.getId().equals(stored.getRootVoteId())) {
                if (stored.getCurrentCycle() == null) {
                    throw InteractionException.dataNotReady();
                }
                if (stored.getCurrentCycle()) {
                    if (previous != null) {
                        throw InteractionException.dataNotReady();
                    }
                    previous = stored;
                }
            }
        }
        if (previous != null) {
            Vote active = requireVote(trip, previous.getActiveVoteId());
            if (active.getResolutionState() != Vote.ResolutionState.CONFIRMED) {
                throw invalidAction();
            }
            previous.setCurrentCycle(false);
            writes.save(previous, Instant.now());
        }
        List<VoteOption> options = new ArrayList<>();
        for (ObjectId place : places) {
            access.requireSelectedPlace(place);
            options.add(newOption(place));
        }
        Vote root = newRound(trip, item, actor, options, request.getExpiresAt(), Instant.now());
        root.setRootVoteId(root.getId());
        root.setRoundNumber(1);
        root.setActiveVoteId(root.getId());
        root.setTieBreakUsed(false);
        root.setNoBallotRetryUsed(false);
        root.setCurrentCycle(true);
        root.setReconfirmationRequired(false);
        root.setRunoffDurationSeconds(request.getRunoffDurationSeconds());
        if (previous != null) {
            root.setPreviousRootVoteId(previous.getId());
        }
        votes.insert(root);
        publish(root, TripEvent.Action.OPTION_ADDED, actor);
        Decision decision = new Decision(root, root, actor, requestId, payloadHash, null);
        return remember(decision, null, 201).getResponse();
    }

    /**
     * Scheduler enters through the Spring proxy: one transaction per expired round.
     */
    @Transactional(transactionManager = "mongoTransactionManager")
    public void expire(ObjectId tripId, ObjectId voteId) {
        access.acquireGuard(tripId);
        Vote vote = requireVote(tripId, voteId);
        Vote root = views.rootFor(vote);
        views.toResponse(vote, root, null, Instant.now());
        if (!Boolean.TRUE.equals(root.getCurrentCycle()) || !voteId.equals(root.getActiveVoteId())
                || vote.getResolutionState() != Vote.ResolutionState.PENDING
                || vote.getStatus() != Vote.VoteStatus.OPEN || vote.getExpiresAt().isAfter(Instant.now())) {
            return;
        }
        closeRound(vote, root, Instant.now(), null);
    }

    /** Membership caller already owns the transaction and Trip guard. */
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void reconcileAfterMembershipChange(ObjectId tripId) {
        for (Vote root : votes.findByTripId(tripId)) {
            if (!Boolean.TRUE.equals(root.getCurrentCycle())) {
                continue;
            }
            Vote active = root;
            if (!root.getId().equals(root.getActiveVoteId())) {
                active = requireVote(tripId, root.getActiveVoteId());
            }
            settleTie(active, root, Instant.now());
        }
    }

    // Replay phải kiểm tra quyền hiện tại nhưng không yêu cầu version mới:
    // một request đã commit đương nhiên đã làm version thay đổi.
    private Decision prepare(String tripId, String voteId, String actorId, String key, String action,
            Long expectedVersion, String payloadHash, boolean organizerOnly) {
        ObjectId trip = InteractionValidation.parseId(tripId, "tripId");
        ObjectId id = InteractionValidation.parseId(voteId, "voteId");
        ObjectId actor = InteractionValidation.parseId(actorId, "actorUserId");
        InteractionValidation.requireExpectedVersion(expectedVersion);
        String requestId = requests.requestId(actor, "/trips/" + trip + "/votes/" + id + "/" + action, key);
        Vote vote = requireLifecycleTarget(trip, id, actor, organizerOnly);
        VoteRequest replay = requests.findStored(requestId, payloadHash, Instant.now());
        if (replay != null) {
            return new Decision(vote, null, actor, requestId, payloadHash, replay);
        }
        access.acquireGuard(trip);
        vote = requireLifecycleTarget(trip, id, actor, organizerOnly);
        Vote root = views.rootFor(vote);
        // Mapping also validates persisted options, ballots and root metadata.
        views.toResponse(vote, root, actor, Instant.now());
        if (!Boolean.TRUE.equals(root.getCurrentCycle()) || !id.equals(root.getActiveVoteId())) {
            throw invalidAction();
        }
        InteractionValidation.requireMatchingVersion(vote.getVersion(), expectedVersion);
        return new Decision(vote, root, actor, requestId, payloadHash, null);
    }

    private Vote requireLifecycleTarget(ObjectId trip, ObjectId voteId, ObjectId actor, boolean organizerOnly) {
        TripMember member = access.requireWritableMember(trip, actor);
        if (organizerOnly && member.getRole() != TripMember.TripRole.ORGANIZER) {
            throw InteractionException.forbidden();
        }
        Vote vote = requireVote(trip, voteId);
        if (!organizerOnly && member.getRole() != TripMember.TripRole.ORGANIZER
                && !actor.equals(vote.getCreatedByUserId())) {
            throw InteractionException.forbidden();
        }
        access.requireWritableItem(trip, vote.getItemId(), actor);
        return vote;
    }

    private void closeRound(Vote vote, Vote root, Instant now, ObjectId actorId) {
        requirePending(vote);
        vote.setStatus(Vote.VoteStatus.CLOSED);
        vote.setCloseReason(Vote.CloseReason.MANUAL);
        if (!vote.getExpiresAt().isAfter(now)) {
            vote.setCloseReason(Vote.CloseReason.DEADLINE);
        }
        vote.setClosedWithoutBallots(views.eligibleBallots(vote).isEmpty());
        writes.save(vote, now);
        publish(vote, TripEvent.Action.CLOSED, actorId);
        settleTie(vote, root, now);
    }

    // Dùng chung cho đóng thủ công, hết hạn và thu hồi phiếu.
    // Guard + transaction + CAS bảo vệ cả root và vòng phụ trong cùng lần ghi.
    private void settleTie(Vote vote, Vote root, Instant now) {
        if (vote.getStatus() != Vote.VoteStatus.CLOSED || vote.getResolutionState() != Vote.ResolutionState.PENDING) {
            return;
        }
        List<VoteBallot> ballots = views.eligibleBallots(vote);
        List<ObjectId> leaders = leaders(vote, ballots);
        if (ballots.isEmpty() || leaders.size() < 2 || Boolean.TRUE.equals(root.getTieBreakUsed())) {
            return;
        }
        List<VoteOption> options = new ArrayList<>();
        for (VoteOption option : vote.getOptions()) {
            if (leaders.contains(option.getId())) {
                options.add(newOption(option.getPlaceId()));
            }
        }
        long seconds = Duration.between(root.getCreatedAt(), root.getExpiresAt()).getSeconds();
        if (root.getRunoffDurationSeconds() != null) {
            seconds = root.getRunoffDurationSeconds();
        }
        if (seconds < 1) {
            seconds = 1;
        }
        Instant deadline;
        try {
            deadline = now.plusSeconds(seconds);
        } catch (java.time.DateTimeException | ArithmeticException exception) {
            throw InteractionException.invalidInput("Thời lượng vòng phụ quá lớn.");
        }
        Vote runoff = newRound(vote.getTripId(), vote.getItemId(), root.getCreatedByUserId(), options, deadline, now);
        runoff.setRootVoteId(root.getId());
        runoff.setParentVoteId(vote.getId());
        runoff.setRoundNumber(2);
        vote.setResolutionState(Vote.ResolutionState.SUPERSEDED);
        root.setTieBreakUsed(true);
        root.setActiveVoteId(runoff.getId());
        // Release the PENDING slot before inserting the child (partial unique index).
        saveRoundAndRoot(vote, root, now);
        votes.insert(runoff);
        events.publishAfterCommit(new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.VOTE_UPDATED,
                vote.getTripId().toHexString(), vote.getId().toHexString(), vote.getItemId().toHexString(),
                TripEvent.Action.RUNOFF_CREATED, vote.getVersion(), now, List.of(),
                List.of(vote.getItemId().toHexString()), List.of(), runoff.getId().toHexString()));
        publish(runoff, TripEvent.Action.RUNOFF_CREATED);
    }

    private VoteRequest remember(Decision decision, ConfirmedItemResponse item) {
        return remember(decision, item, 200);
    }

    private VoteRequest remember(Decision decision, ConfirmedItemResponse item, int statusCode) {
        VoteRequest stored = new VoteRequest();
        stored.setId(decision.requestId);
        stored.setActorUserId(decision.actor);
        stored.setTripId(decision.vote.getTripId());
        stored.setItemId(decision.vote.getItemId());
        stored.setPayloadHash(decision.payloadHash);
        stored.setStatusCode(statusCode);
        stored.setResponse(views.toResponse(decision.vote, decision.root, decision.actor, Instant.now()));
        stored.setConfirmedItem(item);
        requests.saveStored(stored, Instant.now());
        return stored;
    }

    private void saveRoundAndRoot(Vote vote, Vote root, Instant now) {
        writes.save(vote, now);
        if (!vote.getId().equals(root.getId())) {
            writes.save(root, now);
        }
    }

    private List<ObjectId> leaders(Vote vote, List<VoteBallot> ballots) {
        List<ObjectId> leaders = new ArrayList<>();
        int highest = 0;
        for (VoteOption option : vote.getOptions()) {
            int count = 0;
            for (VoteBallot ballot : ballots) {
                if (option.getId().equals(ballot.getOptionId())) {
                    count++;
                }
            }
            if (count > highest) {
                highest = count;
                leaders.clear();
            }
            if (count == highest) {
                leaders.add(option.getId());
            }
        }
        return leaders;
    }

    private VoteOption option(Vote vote, ObjectId optionId) {
        for (VoteOption option : vote.getOptions()) {
            if (optionId.equals(option.getId())) {
                return option;
            }
        }
        throw InteractionException.optionNotEligible();
    }

    private boolean canCancel(Vote vote, List<VoteBallot> ballots) {
        return vote.getCloseReason() == Vote.CloseReason.MANUAL
                && Boolean.TRUE.equals(vote.getClosedWithoutBallots()) && ballots.isEmpty();
    }

    private void requirePending(Vote vote) {
        if (vote.getResolutionState() != Vote.ResolutionState.PENDING) {
            throw invalidAction();
        }
    }

    private void requireClosedPending(Vote vote) {
        requirePending(vote);
        if (vote.getStatus() != Vote.VoteStatus.CLOSED) {
            throw invalidAction();
        }
    }

    private void requireFuture(Instant deadline) {
        if (deadline == null || !deadline.isAfter(Instant.now())) {
            throw InteractionException.invalidInput("expiresAt phải nằm trong tương lai.");
        }
    }

    private Vote requireVote(ObjectId tripId, ObjectId voteId) {
        return votes.findByIdAndTripId(voteId, tripId).orElseThrow(InteractionException::voteNotFound);
    }

    private VoteOption newOption(ObjectId placeId) {
        VoteOption option = new VoteOption();
        option.setId(new ObjectId());
        option.setPlaceId(placeId);
        return option;
    }

    private Vote newRound(ObjectId trip, ObjectId item, ObjectId creator, List<VoteOption> options,
            Instant deadline, Instant now) {
        Vote vote = new Vote();
        vote.setId(new ObjectId());
        vote.setTripId(trip);
        vote.setItemId(item);
        vote.setCreatedByUserId(creator);
        vote.setVersion(1L);
        vote.setStatus(Vote.VoteStatus.OPEN);
        vote.setResolutionState(Vote.ResolutionState.PENDING);
        vote.setExpiresAt(deadline);
        vote.setCreatedAt(now);
        vote.setUpdatedAt(now);
        vote.setOptions(options);
        vote.setBallots(List.of());
        return vote;
    }

    private void publish(Vote vote, TripEvent.Action action) {
        publish(vote, action, null);
    }

    private void publish(Vote vote, TripEvent.Action action, ObjectId actorId) {
        events.publishAfterCommit(new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.VOTE_UPDATED,
                vote.getTripId().toHexString(), vote.getId().toHexString(), vote.getItemId().toHexString(), action,
                vote.getVersion(), Instant.now(), List.of(), List.of(vote.getItemId().toHexString()), List.of(),
                null, actorId == null ? null : actorId.toHexString()));
    }

    private InteractionException invalidAction() {
        return new InteractionException(HttpStatus.CONFLICT, "INVALID_VOTE_ACTION",
                "Không thể thực hiện thao tác này ở trạng thái Vote hiện tại.");
    }

    private record Decision(Vote vote, Vote root, ObjectId actor, String requestId, String payloadHash,
            VoteRequest replay) {
    }
}

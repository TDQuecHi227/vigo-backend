package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripStreamLifecycle;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.VoteMembershipWriteRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.service.contract.InteractionMembershipHandler;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InteractionMembershipService implements InteractionMembershipHandler {

    private final CommentRepository comments;
    private final VoteRepository votes;
    private final VoteMembershipWriteRepository voteWrites;
    private final TripMemberRepository members;
    private final InteractionWriteSupport writes;
    private final TripEventPublisher events;
    private final TripStreamLifecycle streams;
    private final VoteLifecycleService lifecycle;

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void memberRemoved(ObjectId tripId, ObjectId membershipId, ObjectId userId) {
        process(tripId, membershipId, userId, TripEvent.Action.MEMBER_REMOVED, true);
    }

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void memberLeft(ObjectId tripId, ObjectId membershipId, ObjectId userId) {
        process(tripId, membershipId, userId, TripEvent.Action.MEMBER_LEFT, true);
    }

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void memberBecameViewer(ObjectId tripId, ObjectId membershipId, ObjectId userId) {
        process(tripId, membershipId, userId, TripEvent.Action.ROLE_CHANGED, false);
    }

    private void process(ObjectId tripId, ObjectId membershipId, ObjectId userId, TripEvent.Action action,
                         boolean removeComments) {
        writes.requireIds(tripId, membershipId, userId);
        writes.acquire(tripId);
        validateMembership(tripId, membershipId, userId, removeComments);
        Set<ObjectId> affectedItems = new LinkedHashSet<>();

        if (removeComments) {
            for (Comment comment : comments.findByTripIdAndMemberId(tripId, membershipId)) {
                affectedItems.add(comment.getItemId());
            }
            comments.deleteByTripIdAndMemberId(tripId, membershipId);
            // Đăng ký đóng trước các callback broadcast; rollback sẽ không đóng stream.
            streams.closeUserAfterCommit(tripId, userId);
        }

        revokeBallots(tripId, userId, affectedItems);
        lifecycle.reconcileAfterMembershipChange(tripId);
        long version = writes.collaborationVersion(tripId);
        events.publishAfterCommit(new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.MEMBERSHIP_UPDATED,
                tripId.toHexString(), membershipId.toHexString(), null, action, version, Instant.now(),
                List.of(), stringIds(affectedItems), List.of()));
    }

    private void validateMembership(ObjectId tripId, ObjectId membershipId, ObjectId userId, boolean removingMember) {
        TripMember existing = members.findById(membershipId).orElse(null);
        if (existing != null && (!tripId.equals(existing.getTripId()) || !userId.equals(existing.getUserId()))) {
            throw InteractionException.invalidInput("membershipId không thuộc user/Trip của hook.");
        }
        if (!removingMember && (existing == null || existing.getRole() != TripMember.TripRole.VIEWER)) {
            throw InteractionException.invalidInput("Gọi hook chuyển Viewer sau khi đã cập nhật role trong cùng transaction.");
        }
    }

    private void revokeBallots(ObjectId tripId, ObjectId userId, Set<ObjectId> affectedItems) {
        List<Vote> tripVotes = votes.findByTripId(tripId);
        Map<ObjectId, Vote> byId = new HashMap<>();
        Map<ObjectId, Vote> currentRoots = new HashMap<>();
        Set<ObjectId> changed = new LinkedHashSet<>();

        for (Vote vote : tripVotes) {
            validateVote(vote, tripId);
            byId.put(vote.getId(), vote);
            if (Boolean.TRUE.equals(vote.getCurrentCycle())) {
                if (!vote.getId().equals(vote.getRootVoteId()) || currentRoots.put(vote.getItemId(), vote) != null) {
                    throw InteractionException.dataNotReady();
                }
            }
            List<VoteBallot> retained = new ArrayList<>();
            for (VoteBallot ballot : vote.getBallots()) {
                if (ballot == null || ballot.getUserId() == null) {
                    throw InteractionException.dataNotReady();
                }
                if (!userId.equals(ballot.getUserId())) {
                    retained.add(ballot);
                }
            }
            if (retained.size() != vote.getBallots().size()) {
                vote.setBallots(retained);
                changed.add(vote.getId());
                affectedItems.add(vote.getItemId());
            }
        }

        // Chỉ vòng quyết định hiện tại hoặc kết quả cũ đang được giữ trong lịch trình cần chốt lại.
        // Lịch sử vẫn bị loại phiếu nhưng không mở lại hàng loạt các chu kỳ cũ.
        for (Vote root : tripVotes) {
            if (!root.getId().equals(root.getRootVoteId())) {
                continue;
            }
            Vote active = byId.get(root.getActiveVoteId());
            if (active == null || !root.getId().equals(active.getRootVoteId())
                    || !root.getItemId().equals(active.getItemId()) || root.getCurrentCycle() == null
                    || root.getTieBreakUsed() == null || root.getNoBallotRetryUsed() == null
                    || root.getReconfirmationRequired() == null) {
                throw InteractionException.dataNotReady();
            }
            if (!changed.contains(active.getId()) || active.getResolutionState() != Vote.ResolutionState.CONFIRMED) {
                continue;
            }
            Vote current = currentRoots.get(root.getItemId());
            boolean isCurrent = current != null && current.getId().equals(root.getId());
            boolean isPreviousSelection = current != null && root.getId().equals(current.getPreviousRootVoteId());
            if (isCurrent || isPreviousSelection) {
                root.setReconfirmationRequired(true);
                changed.add(root.getId());
            }
            if (isCurrent) {
                active.setStatus(Vote.VoteStatus.CLOSED);
                active.setResolutionState(Vote.ResolutionState.PENDING);
                active.setCloseReason(Vote.CloseReason.DEADLINE);
                active.setClosedWithoutBallots(false);
                active.setSelectedOptionId(null);
                changed.add(active.getId());
            }
        }

        requireAtMostOnePending(tripVotes);
        Instant now = Instant.now();
        for (ObjectId id : changed) {
            Vote desired = byId.get(id);
            Vote updated = voteWrites.applyRevocation(desired, desired.getVersion(), now);
            if (updated == null) {
                throw InteractionException.versionConflict();
            }
            events.publishAfterCommit(new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.VOTE_UPDATED,
                    tripId.toHexString(), id.toHexString(), desired.getItemId().toHexString(),
                    TripEvent.Action.RESULTS_RECALCULATED, updated.getVersion(), now, List.of(),
                    List.of(desired.getItemId().toHexString()), List.of()));
        }
    }

    private void validateVote(Vote vote, ObjectId tripId) {
        InteractionValidation.requireStoredVersion(vote.getVersion());
        if (vote.getId() == null || !tripId.equals(vote.getTripId()) || vote.getItemId() == null
                || vote.getRootVoteId() == null || vote.getStatus() == null || vote.getResolutionState() == null
                || vote.getBallots() == null) {
            throw InteractionException.dataNotReady();
        }
    }

    private void requireAtMostOnePending(List<Vote> tripVotes) {
        Set<ObjectId> pendingItems = new LinkedHashSet<>();
        for (Vote vote : tripVotes) {
            if (vote.getResolutionState() == Vote.ResolutionState.PENDING && !pendingItems.add(vote.getItemId())) {
                throw InteractionException.dataNotReady();
            }
        }
    }

    private List<String> stringIds(Set<ObjectId> ids) {
        List<String> values = new ArrayList<>();
        for (ObjectId id : ids) {
            if (id == null) {
                throw InteractionException.dataNotReady();
            }
            values.add(id.toHexString());
        }
        return values;
    }
}

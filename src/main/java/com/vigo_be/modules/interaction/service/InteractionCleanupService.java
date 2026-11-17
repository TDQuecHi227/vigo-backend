package com.vigo_be.modules.interaction.service;

import java.util.List;

import com.vigo_be.infrastructure.sse.TripStreamLifecycle;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.repository.VoteRequestRepository;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InteractionCleanupService implements InteractionCleanup {

    private final CommentRepository comments;
    private final VoteRepository votes;
    private final VoteRequestRepository requests;
    private final InteractionWriteSupport writes;
    private final TripStreamLifecycle streams;

    @Override
    public InteractionCleanupPreview previewForItems(ObjectId tripId, List<ObjectId> itemIds) {
        writes.requireIds(tripId);
        writes.requireItemIds(itemIds);
        if (itemIds.isEmpty()) {
            return new InteractionCleanupPreview(0, 0);
        }
        return new InteractionCleanupPreview(votes.countByTripIdAndItemIdIn(tripId, itemIds),
                comments.countByTripIdAndItemIdIn(tripId, itemIds));
    }

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void deleteForItems(ObjectId tripId, List<ObjectId> itemIds) {
        writes.requireItemIds(itemIds);
        writes.acquire(tripId);
        if (itemIds.isEmpty()) {
            return;
        }
        // Xóa theo Trip + item, không chỉ Vote hiện hành. Option/ballot nhúng cũng bị xóa.
        votes.deleteByTripIdAndItemIdIn(tripId, itemIds);
        comments.deleteByTripIdAndItemIdIn(tripId, itemIds);
        requests.deleteByTripIdAndItemIdIn(tripId, itemIds);
        // Caller A publish sự kiện xóa item/đổi ngày sau commit, không phát từng Comment.
    }

    @Override
    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void deleteForTrip(ObjectId tripId) {
        // Gọi hook trước khi caller xóa document Trip để guard còn kiểm tra được Trip.
        writes.acquire(tripId);
        votes.deleteByTripId(tripId);
        comments.deleteByTripId(tripId);
        requests.deleteByTripId(tripId);
        streams.closeTripAfterCommit(tripId);
    }
}

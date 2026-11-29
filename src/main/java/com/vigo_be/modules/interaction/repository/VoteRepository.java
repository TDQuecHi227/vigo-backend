package com.vigo_be.modules.interaction.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

import com.vigo_be.modules.interaction.model.Vote;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface VoteRepository extends MongoRepository<Vote, ObjectId> {

    List<Vote> findTop50ByStatusAndResolutionStateAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
            Vote.VoteStatus status, Vote.ResolutionState resolutionState, Instant deadline);

    List<Vote> findByTripIdAndItemIdOrderByCreatedAtDescIdDesc(ObjectId tripId, ObjectId itemId);

    Optional<Vote> findByIdAndTripId(ObjectId id, ObjectId tripId);

    long countByTripIdAndItemIdIn(ObjectId tripId, Collection<ObjectId> itemIds);

    List<Vote> findByTripId(ObjectId tripId);

    long deleteByTripIdAndItemIdIn(ObjectId tripId, Collection<ObjectId> itemIds);

    long deleteByTripId(ObjectId tripId);
}

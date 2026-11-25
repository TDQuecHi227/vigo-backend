package com.vigo_be.modules.interaction.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.interaction.model.Comment;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CommentRepository extends MongoRepository<Comment, ObjectId> {

    Page<Comment> findByTripIdAndItemId(ObjectId tripId, ObjectId itemId, Pageable pageable);

    Optional<Comment> findByIdAndTripId(ObjectId id, ObjectId tripId);

    long countByTripIdAndItemIdIn(ObjectId tripId, Collection<ObjectId> itemIds);

    List<Comment> findByTripIdAndMemberId(ObjectId tripId, ObjectId memberId);

    long deleteByTripIdAndItemIdIn(ObjectId tripId, Collection<ObjectId> itemIds);

    long deleteByTripIdAndMemberId(ObjectId tripId, ObjectId memberId);

    long deleteByTripId(ObjectId tripId);
}

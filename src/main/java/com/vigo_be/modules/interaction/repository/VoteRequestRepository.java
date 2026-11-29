package com.vigo_be.modules.interaction.repository;

import java.util.Collection;
import com.vigo_be.modules.interaction.model.VoteRequest;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface VoteRequestRepository extends MongoRepository<VoteRequest, String> {

    long deleteByTripIdAndItemIdIn(ObjectId tripId, Collection<ObjectId> itemIds);

    long deleteByTripId(ObjectId tripId);
}

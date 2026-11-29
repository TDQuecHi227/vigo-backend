package com.vigo_be.modules.trip.repository;

import java.util.Optional;

import com.vigo_be.modules.trip.model.TripMemberRemoval;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface TripMemberRemovalRepository extends MongoRepository<TripMemberRemoval, ObjectId> {

    Optional<TripMemberRemoval> findByTripIdAndUserId(ObjectId tripId,ObjectId userId);

    long deleteByTripId(ObjectId tripId);
}

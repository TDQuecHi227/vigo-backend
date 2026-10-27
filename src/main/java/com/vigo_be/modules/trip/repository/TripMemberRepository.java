package com.vigo_be.modules.trip.repository;

import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.trip.model.TripMember;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface TripMemberRepository extends MongoRepository<TripMember, ObjectId> {

    List<TripMember> findByTripId(ObjectId tripId);

    List<TripMember> findByUserId(ObjectId userId);

    Optional<TripMember> findByTripIdAndUserId(ObjectId tripId, ObjectId userId);

    boolean existsByTripIdAndUserId(ObjectId tripId, ObjectId userId);

    long countByTripId(ObjectId tripId);

    long deleteByTripIdAndUserId(ObjectId tripId, ObjectId userId);

    long deleteByTripId(ObjectId tripId);
}

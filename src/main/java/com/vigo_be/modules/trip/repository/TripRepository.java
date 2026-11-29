package com.vigo_be.modules.trip.repository;

import java.util.Collection;
import java.util.Optional;

import com.vigo_be.modules.trip.model.Trip;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface TripRepository extends MongoRepository<Trip, ObjectId> {

    Page<Trip> findByIdIn(Collection<ObjectId> tripIds, Pageable pageable);

    Optional<Trip> findByInvitations_TokenHash(String tokenHash);
}

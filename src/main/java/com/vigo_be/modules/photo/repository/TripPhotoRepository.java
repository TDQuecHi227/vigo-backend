package com.vigo_be.modules.photo.repository;

import com.vigo_be.modules.photo.model.TripPhoto;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface TripPhotoRepository extends MongoRepository<TripPhoto, ObjectId> {
    List<TripPhoto> findByTripIdAndItineraryItemIdOrderByCreatedAtDesc(
            ObjectId tripId,
            ObjectId itineraryItemId);

    Optional<TripPhoto> findByIdAndTripIdAndItineraryItemId(
            ObjectId id,
            ObjectId tripId,
            ObjectId itineraryItemId);
}

package com.vigo_be.modules.place.repository;

import java.util.Optional;

import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PlaceRepository
        extends MongoRepository<Place, ObjectId> {

    Optional<Place> findByProviderAndExternalPlaceId(
            PlaceProvider provider,
            String externalPlaceId
    );

    Optional<Place> findByIdAndProvider(ObjectId id, PlaceProvider provider);
}

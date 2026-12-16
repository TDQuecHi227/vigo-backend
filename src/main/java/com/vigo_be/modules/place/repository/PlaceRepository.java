package com.vigo_be.modules.place.repository;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

import com.vigo_be.modules.place.model.MealSlot;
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

    List<Place> findByProviderAndExternalPlaceIdIn(PlaceProvider provider, Collection<String> externalPlaceIds);

    List<Place> findByProviderAndIsCuratedLocalTrue(PlaceProvider provider);

    List<Place> findByDestinationKeyAndIsCuratedLocalTrue(String destinationKey);

    List<Place> findByDestinationKeyAndIsCuratedLocalTrueAndMealSlotsContaining(
            String destinationKey,
            MealSlot mealSlot
    );
}

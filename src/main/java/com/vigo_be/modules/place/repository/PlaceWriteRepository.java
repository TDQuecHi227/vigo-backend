package com.vigo_be.modules.place.repository;

import java.time.Instant;

import com.vigo_be.modules.place.exception.PlaceException;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PlaceWriteRepository {
    private final MongoTemplate mongo;
    private final PlaceRepository places;

    /** The compound unique index keeps a single internal ID for a provider identity. */
    public Place resolve(Place selected, Instant now) {
        PlaceProvider provider = selected.getProvider() != null
                ? selected.getProvider()
                : PlaceProvider.GOONG;
        Query query = Query.query(Criteria.where("provider").is(provider)
                .and("externalPlaceId").is(selected.getExternalPlaceId()));
        Update update = new Update().setOnInsert("_id", new ObjectId())
                .set("provider", provider)
                .set("externalPlaceId", selected.getExternalPlaceId())
                .set("name", selected.getName())
                .set("address", selected.getAddress())
                .set("latitude", selected.getLatitude())
                .set("longitude", selected.getLongitude())
                .set("categories", selected.getCategories())
                .set("rating", selected.getRating())
                .set("priceLevel", selected.getPriceLevel())
                .set("imageUrl", selected.getImageUrl())
                .set("phone", selected.getPhone())
                .set("website", selected.getWebsite())
                .set("openingHours", selected.getOpeningHours())
                .set("sourceAttribution", selected.getSourceAttribution())
                .set("sourceUrl", selected.getSourceUrl())
                .set("updatedAt", now);
        if (selected.getDescription() != null) {
            update.set("description", selected.getDescription());
        }
        if (selected.getDestinationKey() != null) {
            update.set("destinationKey", selected.getDestinationKey());
        }
        if (selected.getMealSlots() != null) {
            update.set("mealSlots", selected.getMealSlots());
        }
        if (selected.getSpecialties() != null) {
            update.set("specialties", selected.getSpecialties());
        }
        if (selected.getIsCuratedLocal() != null) {
            update.set("isCuratedLocal", selected.getIsCuratedLocal());
        }
        try {
            Place result = mongo.findAndModify(query, update,
                    FindAndModifyOptions.options().upsert(true).returnNew(true), Place.class);
            if (result != null) {
                return result;
            }
        } catch (DuplicateKeyException ex) {
            return places.findByProviderAndExternalPlaceId(provider, selected.getExternalPlaceId())
                    .orElseThrow(this::busy);
        }
        throw busy();
    }

    private PlaceException busy() {
        return new PlaceException(HttpStatus.SERVICE_UNAVAILABLE, "PLACES_BUSY",
                "Địa điểm đang được cập nhật. Vui lòng thử lại.");
    }
}

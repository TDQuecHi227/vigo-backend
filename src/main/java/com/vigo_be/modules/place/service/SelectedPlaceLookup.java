package com.vigo_be.modules.place.service;

import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.repository.PlaceRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SelectedPlaceLookup implements PlaceLookup {
    private final PlaceRepository places;

    @Override
    public void requireSelectedPlace(ObjectId placeId) {
        if (placeId == null || places.findByIdAndProvider(placeId, Place.PlaceProvider.GEOAPIFY).isEmpty()) {
            throw new InteractionException(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND",
                    "Địa điểm chưa được lưu. Vui lòng chọn lại từ kết quả tìm kiếm.");
        }
    }
}

package com.vigo_be.modules.interaction.service.contract;

import org.bson.types.ObjectId;

/** Kiểm tra ID nội bộ của một địa điểm đã được chọn. A triển khai, test B dùng mock. */
public interface PlaceLookup {

    void requireSelectedPlace(ObjectId placeId);
}

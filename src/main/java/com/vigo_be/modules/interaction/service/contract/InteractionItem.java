package com.vigo_be.modules.interaction.service.contract;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.bson.types.ObjectId;

// Chỉ mang dữ liệu B cần từ Itinerary, không đưa model Trip của A vào logic B.
@Getter
@AllArgsConstructor
public class InteractionItem {

    private final ObjectId tripId;
    private final ObjectId itemId;
    private final ObjectId placeId;
    private final long version;
}

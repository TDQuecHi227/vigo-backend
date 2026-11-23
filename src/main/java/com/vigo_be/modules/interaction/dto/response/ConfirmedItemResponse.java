package com.vigo_be.modules.interaction.dto.response;

import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ConfirmedItemResponse {
    private String tripId;
    private String itemId;
    private String placeId;
    private long version;

    public ConfirmedItemResponse(InteractionItem item) {
        tripId = item.getTripId().toHexString();
        itemId = item.getItemId().toHexString();
        placeId = item.getPlaceId().toHexString();
        version = item.getVersion();
    }
}

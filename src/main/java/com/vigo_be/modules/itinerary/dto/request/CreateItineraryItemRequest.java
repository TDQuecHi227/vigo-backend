package com.vigo_be.modules.itinerary.dto.request;

import com.vigo_be.modules.place.model.PlaceCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateItineraryItemRequest(

        @NotBlank(message = "Tên hoạt động là bắt buộc")
        @Size(max = 200, message = "Tên hoạt động tối đa 200 ký tự")
        String title,

        @NotBlank(message = "Giờ bắt đầu là bắt buộc")
        @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]", message = "Giờ bắt đầu phải có định dạng HH:mm")
        String startTime,

        @NotBlank(message = "Giờ kết thúc là bắt buộc")
        @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]", message = "Giờ kết thúc phải có định dạng HH:mm")
        String endTime,

        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String note,

        Boolean flexible,

        PlaceCategory category,

        String placeId
) {
    public CreateItineraryItemRequest(String title, String startTime, String endTime, String note) {
        this(title, startTime, endTime, note, null, null, null);
    }

    public CreateItineraryItemRequest(String title, String startTime, String endTime, String note, Boolean flexible) {
        this(title, startTime, endTime, note, flexible, null, null);
    }
}

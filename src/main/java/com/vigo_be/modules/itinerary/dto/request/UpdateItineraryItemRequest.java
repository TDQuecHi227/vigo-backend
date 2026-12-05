package com.vigo_be.modules.itinerary.dto.request;

import com.vigo_be.modules.place.model.PlaceCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateItineraryItemRequest(

        @NotNull(message = "Phiên bản hoạt động là bắt buộc")
        @Min(value = 1, message = "Phiên bản phải lớn hơn hoặc bằng 1")
        Long expectedVersion,

        @Size(max = 200, message = "Tên hoạt động tối đa 200 ký tự")
        @Pattern(
                regexp = "(?s).*\\S.*",
                message = "Tên hoạt động không được chỉ chứa khoảng trắng"
        )
        String title,

        @Pattern(
                regexp = "([01][0-9]|2[0-3]):[0-5][0-9]",
                message = "Giờ bắt đầu phải có định dạng HH:mm"
        )
        String startTime,

        @Pattern(
                regexp = "([01][0-9]|2[0-3]):[0-5][0-9]",
                message = "Giờ kết thúc phải có định dạng HH:mm"
        )
        String endTime,

        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String note,

        Boolean flexible,

        PlaceCategory category,

        String placeId
) {
    public UpdateItineraryItemRequest(
            Long expectedVersion,
            String title,
            String startTime,
            String endTime,
            String note
    ) {
        this(expectedVersion, title, startTime, endTime, note, null, null, null);
    }

    public UpdateItineraryItemRequest(
            Long expectedVersion,
            String title,
            String startTime,
            String endTime,
            String note,
            Boolean flexible
    ) {
        this(expectedVersion, title, startTime, endTime, note, flexible, null, null);
    }
}

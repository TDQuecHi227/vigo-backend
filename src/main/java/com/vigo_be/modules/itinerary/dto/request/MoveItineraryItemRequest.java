package com.vigo_be.modules.itinerary.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record MoveItineraryItemRequest(
        @NotBlank(message = "Ngày đích là bắt buộc")
        @Pattern(regexp = "[a-fA-F0-9]{24}", message = "targetDayId không hợp lệ")
        String targetDayId,

        @Min(value = 1, message = "Thứ tự phải lớn hơn hoặc bằng 1")
        Integer targetOrder,

        @NotNull(message = "Phiên bản hoạt động là bắt buộc")
        @Min(value = 1, message = "Phiên bản phải lớn hơn hoặc bằng 1")
        Long expectedVersion
) {
}

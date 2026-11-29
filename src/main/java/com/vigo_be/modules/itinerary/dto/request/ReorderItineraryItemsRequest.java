package com.vigo_be.modules.itinerary.dto.request;

import java.util.List;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ReorderItineraryItemsRequest {
    @NotEmpty(message = "Phải gửi danh sách hoạt động theo thứ tự mới")
    private List<@NotNull @Pattern(regexp = "[a-fA-F0-9]{24}", message = "itemId không hợp lệ") String> itemIds;
}

package com.vigo_be.modules.trip.dto.request;

import java.time.Instant;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TripDateRangePreviewRequest {

    @NotNull(message = "Ngày bắt đầu là bắt buộc")
    private Instant startDate;

    @NotNull(message = "Ngày kết thúc là bắt buộc")
    private Instant endDate;
}

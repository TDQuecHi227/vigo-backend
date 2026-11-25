package com.vigo_be.modules.trip.dto.request;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Getter
@Setter
@NoArgsConstructor
public class UpdateTripRequest {

    @Pattern(regexp = "(?s).*\\S.*", message = "Trip name must not be blank")
    private String name;

    @Pattern(regexp = "(?s).*\\S.*", message = "Destination must not be blank")
    private String destination;

    private String areaId;
    private Double latitude;
    private Double longitude;

    private Instant startDate;
    private Instant endDate;

    @DecimalMin(value = "0", message = "Estimated budget must be non-negative")
    private BigDecimal estimatedBudget;

    @JsonIgnore
    @AssertTrue(message = "End date must be on or after start date")
    public boolean isDateRangeValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }

    @NotNull(message = "Phiên bản chuyến đi là bắt buộc")
    @Min(value = 0, message = "Phiên bản chuyến đi không được âm")
    private Long expectedCollaborationVersion;
}

package com.vigo_be.modules.trip.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApplyTripDateRangeRequest {

    @NotBlank(message = "Preview token là bắt buộc")
    private String previewToken;
}

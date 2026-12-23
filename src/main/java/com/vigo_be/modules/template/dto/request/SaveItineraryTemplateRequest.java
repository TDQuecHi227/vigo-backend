package com.vigo_be.modules.template.dto.request;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SaveItineraryTemplateRequest(
        @NotBlank @Size(max = 160) String name,
        @Size(max = 2000) String description,
        @NotBlank @Size(max = 160) String destination,
        @Min(1) @Max(60) int durationDays,
        @NotNull @DecimalMin("0.0") @Digits(integer = 19, fraction = 0) BigDecimal estimatedBudget,
        @Size(max = 20) List<@NotBlank @Size(max = 40) String> tags,
        @NotEmpty List<@NotNull @Valid TemplateDayRequest> days
) {
    public record TemplateDayRequest(
            @Min(1) int dayNumber,
            @NotNull List<@NotNull @Valid TemplateActivityRequest> activities
    ) {
    }

    public record TemplateActivityRequest(
            @NotBlank @Size(max = 200) String title,
            @Min(1) @Max(100) int order,
            @NotBlank @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]") String startTime,
            @NotBlank @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]") String endTime,
            @Size(max = 2000) String note,
            @Pattern(regexp = "[a-fA-F0-9]{24}") String placeId
    ) {
    }
}

package com.vigo_be.modules.place.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolvePlaceRequest(@NotBlank @Size(min = 2, max = 2048) String externalPlaceId) {
}

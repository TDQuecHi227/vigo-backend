package com.vigo_be.modules.trip.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TripInvitationTokenRequest {

    @NotBlank(message = "Invitation token is required")
    @Size(max = 512, message = "Invitation token is too long")
    private String token;
}
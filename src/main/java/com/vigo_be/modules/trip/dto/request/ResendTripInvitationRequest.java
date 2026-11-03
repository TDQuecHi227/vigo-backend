package com.vigo_be.modules.trip.dto.request;

import java.time.Instant;

import jakarta.validation.constraints.Future;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ResendTripInvitationRequest {

    @Future(message = "Expiration must be in the future")
    private Instant expiresAt;
}
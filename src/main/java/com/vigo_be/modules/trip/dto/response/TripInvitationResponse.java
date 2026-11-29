package com.vigo_be.modules.trip.dto.response;

import java.time.Instant;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;

@Getter
@Setter
@NoArgsConstructor
public class TripInvitationResponse {

    private String id;
    private TripInvitationType type;
    private String email;
    private TripRole role;
    private Instant expiresAt;
    private TripInvitationStatus status;
    private Instant createdAt;
    private String createdBy;
    private EmailDeliveryStatus emailDeliveryStatus;
    private Instant lastSentAt;
}

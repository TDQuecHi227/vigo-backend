package com.vigo_be.modules.trip.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TripInvitationPreviewResponse {

    private String tripId;
    private String tripName;
    private String destination;
    private Instant startDate;
    private Instant endDate;
    private BigDecimal estimatedBudget;
    private TripRole role;
    private TripInvitationType type;
    private TripInvitationStatus status;
    private Instant expiresAt;
    private long memberCount;
    private int maxMembers;
    private String inviterName;
    private boolean alreadyMember;
}

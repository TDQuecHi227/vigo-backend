package com.vigo_be.modules.trip.dto.response;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AcceptTripInvitationResponse {

    private String tripId;
    private String tripName;
    private TripMemberResponse member;
    private boolean alreadyMember;
}

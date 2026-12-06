package com.vigo_be.modules.trip.dto.response;

import java.time.Instant;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TripMemberResponse {

    private String id;
    private String userId;
    private String tripId;
    private String displayName;
    private String email;
    private TripRole role;
    private Instant joinedAt;
}

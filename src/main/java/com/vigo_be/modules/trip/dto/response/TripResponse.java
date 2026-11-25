package com.vigo_be.modules.trip.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TripResponse {

    private String id;
    private String name;
    private String destination;
    private String areaId;
    private Double latitude;
    private Double longitude;
    private Instant startDate;
    private Instant endDate;
    private BigDecimal estimatedBudget;
    private List<TripInvitationResponse> invitations;
    private List<ItineraryDayResponse> itineraryDays;
    private Long collaborationVersion;
    private Instant updatedAt;
}

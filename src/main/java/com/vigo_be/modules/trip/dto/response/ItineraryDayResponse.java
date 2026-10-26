package com.vigo_be.modules.trip.dto.response;

import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ItineraryDayResponse {

    private String id;
    private Instant date;
    private List<ItineraryItemResponse> items;
}

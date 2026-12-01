package com.vigo_be.modules.trip.dto.response;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ItineraryItemResponse {

    private String id;
    private String title;
    private Integer order;
    private String startTime;
    private String endTime;
    private String note;
    private String placeId;
    private boolean flexible;
    private Integer endDayOffset;
    private Long version;
    private Instant updatedAt;
}

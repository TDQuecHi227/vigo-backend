package com.vigo_be.modules.itinerary.dto.response;

import java.time.LocalDate;
import java.util.List;

import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;

public record ItineraryResponse(
                String tripId,
                String timeZone,
                Long collaborationVersion,
                List<Day> days) {

        public record Day(
                        String id,
                        int dayNumber,
                        LocalDate date,
                        List<ItineraryItemResponse> items) {
        }
}
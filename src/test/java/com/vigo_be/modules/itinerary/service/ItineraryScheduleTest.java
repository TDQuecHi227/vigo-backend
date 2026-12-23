package com.vigo_be.modules.itinerary.service;

import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItineraryScheduleTest {

    private final ItinerarySchedule schedule = new ItinerarySchedule();

    @Test
    void createDaysIncludesBothLocalCalendarDates() {
        Instant start = Instant.parse("2026-11-23T17:00:00Z");
        Instant end = Instant.parse("2026-11-25T16:59:59Z");

        List<ItineraryDay> days = schedule.createDays(start, end);

        assertEquals(2, days.size());
        assertEquals(Instant.parse("2026-11-23T17:00:00Z"), days.get(0).getDate());
        assertEquals(Instant.parse("2026-11-24T17:00:00Z"), days.get(1).getDate());
        days.forEach(day -> {
            assertNotNull(day.getId());
            assertEquals(List.of(), day.getItems());
        });
    }

    @Test
    void createDaysAllowsOneDayTrip() {
        Instant date = Instant.parse("2026-11-23T17:00:00Z");

        List<ItineraryDay> days = schedule.createDays(date, date);

        assertEquals(1, days.size());
        assertEquals(date, days.get(0).getDate());
    }

    @Test
    void createDaysRejectsMissingOrReversedDateRange() {
        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> schedule.createDays(null, Instant.parse("2026-11-25T17:00:00Z")));
        ResponseStatusException reversed = assertThrows(ResponseStatusException.class,
                () -> schedule.createDays(Instant.parse("2026-11-25T17:00:00Z"),
                        Instant.parse("2026-11-23T17:00:00Z")));

        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, reversed.getStatusCode());
    }

    @Test
    void resolveTimeRangeTreatsEndBeforeStartAsNextDay() {
        ItinerarySchedule.TimeRange range = schedule.resolveTimeRange(
                Instant.parse("2026-11-23T17:00:00Z"),
                Instant.parse("2026-11-25T16:59:59Z"),
                "23:00",
                "01:00");

        assertEquals(LocalDateTime.parse("2026-11-24T23:00"), range.start());
        assertEquals(LocalDateTime.parse("2026-11-25T01:00"), range.end());
    }

    @Test
    void resolveTimeRangeRejectsEqualTimesAndEndAfterTrip() {
        Instant firstDay = Instant.parse("2026-11-23T17:00:00Z");
        Instant lastDay = Instant.parse("2026-11-23T17:00:00Z");

        ResponseStatusException equalTimes = assertThrows(ResponseStatusException.class,
                () -> schedule.resolveTimeRange(firstDay, lastDay, "10:00", "10:00"));
        ResponseStatusException afterTrip = assertThrows(ResponseStatusException.class,
                () -> schedule.resolveTimeRange(firstDay, lastDay, "23:00", "01:00"));

        assertEquals(HttpStatus.BAD_REQUEST, equalTimes.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, afterTrip.getStatusCode());
    }

    @Test
    void validateNoOverlapRejectsIntersectingFixedActivities() {
        Instant dayDate = Instant.parse("2026-11-23T17:00:00Z");
        Instant tripEnd = Instant.parse("2026-11-24T16:59:59Z");
        ItineraryItem existing = new ItineraryItem();
        existing.setId(new ObjectId("64b000000000000000000001"));
        existing.setTitle("Lunch");
        existing.setStartTime("12:00");
        existing.setEndTime("13:00");
        existing.setFlexible(false);
        ItineraryDay day = new ItineraryDay();
        day.setDate(dayDate);
        day.setItems(new ArrayList<>(List.of(existing)));
        ItinerarySchedule.TimeRange overlapping = schedule.resolveTimeRange(
                dayDate, tripEnd, "12:30", "13:30");

        ItineraryConflictException exception = assertThrows(ItineraryConflictException.class,
                () -> schedule.validateNoOverlap(List.of(day), tripEnd, overlapping, null));

        assertEquals("SCHEDULE_OVERLAP", exception.getCode());
    }

    @Test
    void validateNoOverlapAllowsActivitiesThatOnlyTouchAtBoundary() {
        Instant dayDate = Instant.parse("2026-11-23T17:00:00Z");
        Instant tripEnd = Instant.parse("2026-11-24T16:59:59Z");
        ItineraryItem existing = new ItineraryItem();
        existing.setId(new ObjectId("64b000000000000000000001"));
        existing.setStartTime("12:00");
        existing.setEndTime("13:00");
        existing.setFlexible(false);
        ItineraryDay day = new ItineraryDay();
        day.setDate(dayDate);
        day.setItems(new ArrayList<>(List.of(existing)));
        ItinerarySchedule.TimeRange touching = schedule.resolveTimeRange(
                dayDate, tripEnd, "13:00", "14:00");

        schedule.validateNoOverlap(List.of(day), tripEnd, touching, null);
    }
}

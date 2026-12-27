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

    @Test
    void rebaseKeepsExistingDayIdsAndItemsWhenTripIsExtended() {
        Instant start = Instant.parse("2026-11-23T17:00:00Z");
        Instant end = Instant.parse("2026-11-24T17:00:00Z");
        ItineraryItem item = item("64b000000000000000000002", "Breakfast", "08:00", "09:00");
        ItineraryDay existing = day("64b000000000000000000003", start, List.of(item));

        List<ItineraryDay> rebased = schedule.rebaseDays(List.of(existing), start, end);

        assertEquals(2, rebased.size());
        assertEquals(existing.getId(), rebased.get(0).getId());
        assertEquals(List.of(item), rebased.get(0).getItems());
        assertNotNull(rebased.get(1).getId());
        assertEquals(List.of(), rebased.get(1).getItems());
    }

    @Test
    void rebaseRequiresPreviewBeforeRemovingDays() {
        Instant start = Instant.parse("2026-11-23T17:00:00Z");
        Instant nextDay = Instant.parse("2026-11-24T17:00:00Z");
        List<ItineraryDay> oldDays = List.of(
                day("64b000000000000000000003", start, List.of()),
                day("64b000000000000000000004", nextDay, List.of()));

        ItineraryConflictException exception = assertThrows(ItineraryConflictException.class,
                () -> schedule.rebaseDays(oldDays, start, start));

        assertEquals("CONFIRMATION_REQUIRED", exception.getCode());
    }

    @Test
    void noOverlapCheckIgnoresFlexibleActivitiesAndTheItemBeingUpdated() {
        Instant dayDate = Instant.parse("2026-11-23T17:00:00Z");
        Instant tripEnd = Instant.parse("2026-11-24T16:59:59Z");
        ItineraryItem current = item("64b000000000000000000005", "Current", "12:00", "13:00");
        ItineraryItem flexible = item("64b000000000000000000006", "Hotel", "12:30", "14:00");
        flexible.setFlexible(true);
        ItineraryDay day = day("64b000000000000000000007", dayDate, List.of(current, flexible));
        ItinerarySchedule.TimeRange candidate = schedule.resolveTimeRange(dayDate, tripEnd, "12:30", "13:30");

        schedule.validateNoOverlap(List.of(day), tripEnd, candidate, current.getId());
        schedule.validateNoOverlap(List.of(day), tripEnd, candidate, null, true);
    }

    @Test
    void recalculatesActivityTimesAfterReorderAndReportsChangedItemIds() {
        Instant dayDate = Instant.parse("2026-11-23T17:00:00Z");
        Instant tripEnd = Instant.parse("2026-11-24T16:59:59Z");
        ItineraryItem breakfast = item("64b000000000000000000008", "Breakfast", "08:00", "09:00");
        ItineraryItem museum = item("64b000000000000000000009", "Museum", "10:00", "11:00");

        var changed = schedule.recalculateTimesAfterReorder(
                List.of(breakfast, museum), List.of(museum, breakfast), dayDate, tripEnd, List.of(), null);

        assertEquals("08:00", museum.getStartTime());
        assertEquals("09:00", museum.getEndTime());
        assertEquals("10:00", breakfast.getStartTime());
        assertEquals("11:00", breakfast.getEndTime());
        assertEquals(java.util.Set.of(breakfast.getId(), museum.getId()), changed);
    }

    @Test
    void usesFallbackSlotsWhenReorderedTimesWouldOverlapAnotherDay() {
        Instant dayDate = Instant.parse("2026-11-23T17:00:00Z");
        Instant nextDayDate = Instant.parse("2026-11-24T17:00:00Z");
        Instant tripEnd = Instant.parse("2026-11-25T16:59:59Z");
        ObjectId currentDayId = new ObjectId("64b00000000000000000000a");
        ItineraryItem breakfast = item("64b00000000000000000000b", "Late activity", "23:00", "00:30");
        ItineraryItem museum = item("64b00000000000000000000c", "Early activity", "01:00", "01:30");
        ItineraryItem otherDay = item("64b00000000000000000000d", "Other event", "00:30", "01:00");
        ItineraryDay otherDayPlan = day("64b00000000000000000000e", nextDayDate, List.of(otherDay));

        var changed = schedule.recalculateTimesAfterReorder(
                List.of(breakfast, museum), List.of(museum, breakfast), dayDate, tripEnd,
                List.of(otherDayPlan), currentDayId);

        assertEquals("23:00", museum.getStartTime());
        assertEquals("01:00", breakfast.getStartTime());
        assertEquals(java.util.Set.of(breakfast.getId(), museum.getId()), changed);
    }

    private ItineraryItem item(String id, String title, String start, String end) {
        ItineraryItem item = new ItineraryItem();
        item.setId(new ObjectId(id));
        item.setTitle(title);
        item.setStartTime(start);
        item.setEndTime(end);
        item.setFlexible(false);
        return item;
    }

    private ItineraryDay day(String id, Instant date, List<ItineraryItem> items) {
        ItineraryDay day = new ItineraryDay();
        day.setId(new ObjectId(id));
        day.setDate(date);
        day.setItems(items);
        return day;
    }
}

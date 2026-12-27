package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripMapperTest {

    private final TripMapper mapper = new TripMapper();

    @Test
    void mapsTripScheduleAndDefaultsMissingCollaborationVersionToZero() {
        ObjectId tripId = new ObjectId("64b0000000000000000000d1");
        ObjectId dayId = new ObjectId("64b0000000000000000000d2");
        ObjectId itemId = new ObjectId("64b0000000000000000000d3");
        ItineraryItem item = new ItineraryItem();
        item.setId(itemId);
        item.setTitle("Night market");
        item.setStartTime("23:00");
        item.setEndTime("01:00");
        item.setOrder(1);
        item.setFlexible(true);
        item.setVersion(2L);
        ItineraryDay day = new ItineraryDay();
        day.setId(dayId);
        day.setDate(Instant.parse("2026-12-26T00:00:00Z"));
        day.setItems(List.of(item));
        Trip trip = new Trip();
        trip.setId(tripId);
        trip.setName("Da Nang");
        trip.setItineraryDays(List.of(day));

        var response = mapper.toResponse(trip, false);

        assertEquals(tripId.toHexString(), response.getId());
        assertEquals(0L, response.getCollaborationVersion());
        assertTrue(response.getInvitations().isEmpty());
        assertEquals(1, response.getItineraryDays().size());
        var responseItem = response.getItineraryDays().get(0).getItems().get(0);
        assertEquals(itemId.toHexString(), responseItem.getId());
        assertTrue(responseItem.isFlexible());
        assertEquals(1, responseItem.getEndDayOffset());
    }

    @Test
    void mapsTripMemberIdentifiersAndRole() {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b0000000000000000000d4"));
        member.setTripId(new ObjectId("64b0000000000000000000d1"));
        member.setUserId(new ObjectId("64b0000000000000000000d5"));
        member.setRole(TripMember.TripRole.VIEWER);

        var response = mapper.toResponse(member);

        assertEquals(member.getId().toHexString(), response.getId());
        assertEquals(member.getTripId().toHexString(), response.getTripId());
        assertEquals(member.getUserId().toHexString(), response.getUserId());
        assertEquals(TripMember.TripRole.VIEWER, response.getRole());
    }

    @Test
    void mapsNullCollectionsAsEmptyListsAndNullIdsAsNull() {
        Trip trip = new Trip();
        trip.setItineraryDays(null);
        var tripResponse = mapper.toResponse(trip, true);
        assertTrue(tripResponse.getItineraryDays().isEmpty());
        assertTrue(tripResponse.getInvitations().isEmpty());

        ItineraryItem item = new ItineraryItem();
        item.setStartTime("09:00");
        item.setEndTime("10:00");
        var itemResponse = mapper.toResponse(item);
        assertNull(itemResponse.getId());
        assertNull(itemResponse.getPlaceId());
        assertFalse(itemResponse.isFlexible());
        assertEquals(0, itemResponse.getEndDayOffset());
    }
}

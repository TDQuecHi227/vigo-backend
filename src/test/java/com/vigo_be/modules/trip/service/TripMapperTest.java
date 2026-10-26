package com.vigo_be.modules.trip.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

class TripMapperTest {

    private final TripMapper mapper = new TripMapper();

    @Test
    void nestedIdsAreHexStringsAndOptionalIdsCanBeNull() {
        Trip trip = new Trip();
        trip.setId(new ObjectId());
        ItineraryDay day = new ItineraryDay();
        day.setId(new ObjectId());
        ItineraryItem item = new ItineraryItem();
        item.setId(new ObjectId());
        item.setPlaceId(new ObjectId());
        day.setItems(List.of(item, new ItineraryItem()));
        trip.setItineraryDays(List.of(day));

        var response = mapper.toResponse(trip, false);
        var dayResponse = response.getItineraryDays().getFirst();
        var itemResponse = dayResponse.getItems().getFirst();
        assertEquals(trip.getId().toHexString(), response.getId());
        assertEquals(day.getId().toHexString(), dayResponse.getId());
        assertEquals(item.getId().toHexString(), itemResponse.getId());
        assertEquals(item.getPlaceId().toHexString(), itemResponse.getPlaceId());
        assertNull(dayResponse.getItems().get(1).getPlaceId());
    }

    @Test
    void missingCollectionsBecomeEmptyLists() {
        Trip trip = new Trip();
        assertTrue(mapper.toResponse(trip, true).getInvitations().isEmpty());
        assertTrue(mapper.toResponse(trip, true).getItineraryDays().isEmpty());
        trip.setItineraryDays(List.of(new ItineraryDay()));
        assertTrue(mapper.toResponse(trip, true).getItineraryDays().getFirst().getItems().isEmpty());
    }

    @Test
    void invitationsAreVisibleOnlyWhenAuthorized() {
        Trip trip = new Trip();
        TripInvitation invitation = new TripInvitation();
        invitation.setId(new ObjectId());
        invitation.setEmail("invitee@example.com");
        invitation.setToken("private-token");
        trip.setInvitations(List.of(invitation));

        assertTrue(mapper.toResponse(trip, false).getInvitations().isEmpty());
        var response = mapper.toResponse(trip, true).getInvitations().getFirst();
        assertEquals(invitation.getId().toHexString(), response.getId());
        assertEquals(invitation.getEmail(), response.getEmail());
        assertThrows(NoSuchFieldException.class, () -> response.getClass().getDeclaredField("token"));
    }
}

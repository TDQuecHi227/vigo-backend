package com.vigo_be.modules.trip.service;

import java.util.List;
import java.util.function.Function;

import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.TripMemberResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

@Component
public class TripMapper {

    public TripResponse toResponse(Trip trip, boolean includeInvitations) {
        TripResponse response = new TripResponse();
        response.setId(toHex(trip.getId()));
        response.setName(trip.getName());
        response.setDestination(trip.getDestination());
        response.setLatitude(trip.getLatitude());
        response.setLongitude(trip.getLongitude());
        response.setStartDate(trip.getStartDate());
        response.setEndDate(trip.getEndDate());
        response.setEstimatedBudget(trip.getEstimatedBudget());
        response.setUpdatedAt(trip.getUpdatedAt());
        response.setCollaborationVersion(trip.getCollaborationVersion() == null ? 0L : trip.getCollaborationVersion());
        response.setInvitations(includeInvitations ? map(trip.getInvitations(), this::toResponse) : List.of());
        response.setItineraryDays(map(trip.getItineraryDays(), this::toResponse));
        return response;
    }

    public TripMemberResponse toResponse(TripMember member) {
        TripMemberResponse response = new TripMemberResponse();
        response.setId(toHex(member.getId()));
        response.setTripId(toHex(member.getTripId()));
        response.setUserId(toHex(member.getUserId()));
        response.setRole(member.getRole());
        response.setJoinedAt(member.getJoinedAt());
        return response;
    }

    public TripInvitationResponse toResponse(TripInvitation invitation) {
        TripInvitationResponse response = new TripInvitationResponse();
        response.setId(toHex(invitation.getId()));
        response.setType(invitation.getType());
        response.setEmail(invitation.getEmail());
        response.setRole(invitation.getRole());
        response.setExpiresAt(invitation.getExpiresAt());
        response.setStatus(invitation.getStatus());
        response.setCreatedAt(invitation.getCreatedAt());
        response.setCreatedBy(toHex(invitation.getCreatedBy()));
        response.setEmailDeliveryStatus(invitation.getEmailDeliveryStatus());
        response.setLastSentAt(invitation.getLastSentAt());
        return response;
    }

    private ItineraryDayResponse toResponse(ItineraryDay day) {
        ItineraryDayResponse response = new ItineraryDayResponse();
        response.setId(toHex(day.getId()));
        response.setDate(day.getDate());
        response.setItems(map(day.getItems(), this::toResponse));
        return response;
    }

    public ItineraryItemResponse toResponse(ItineraryItem item) {
        ItineraryItemResponse response = new ItineraryItemResponse();
        response.setTitle(item.getTitle());
        response.setOrder(item.getOrder());
        response.setStartTime(item.getStartTime());
        response.setEndTime(item.getEndTime());
        response.setNote(item.getNote());
        response.setPlaceId(toHex(item.getPlaceId()));
        response.setCategory(item.getCategory());
        response.setFlexible(Boolean.TRUE.equals(item.getFlexible()));
        response.setEndDayOffset(item.getEndTime() != null && item.getStartTime() != null
                && item.getEndTime().compareTo(item.getStartTime()) < 0 ? 1 : 0);
        response.setId(toHex(item.getId()));
        response.setVersion(item.getVersion());
        response.setUpdatedAt(item.getUpdatedAt());
        return response;
    }

    private String toHex(ObjectId id) {
        return id == null ? null : id.toHexString();
    }

    private <T, R> List<R> map(List<T> source, Function<T, R> mapper) {
        return source == null ? List.of() : source.stream().map(mapper).toList();
    }
}

package com.vigo_be.modules.trip.service;

import java.time.Instant;

import com.vigo_be.modules.trip.model.TripMember.TripRole;

public interface TripInvitationMailGateway {

    void sendInvitation(
            String recipient,
            String tripName,
            TripRole role,
            Instant expiresAt,
            String invitationUrl
    );
}
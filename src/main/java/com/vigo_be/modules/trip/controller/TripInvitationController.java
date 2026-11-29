package com.vigo_be.modules.trip.controller;

import java.util.List;

import com.vigo_be.modules.trip.dto.request.CreateTripInvitationRequest;
import com.vigo_be.modules.trip.dto.response.CreateTripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.service.TripInvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trips/{tripId}/invitations")
@RequiredArgsConstructor
public class TripInvitationController {

    private final TripInvitationService invitationService;

    @PostMapping
    public ResponseEntity<CreateTripInvitationResponse> createInvitation(
            @PathVariable String tripId,
            Authentication authentication,
            @Valid @RequestBody CreateTripInvitationRequest request) {

        CreateTripInvitationResponse response =
                invitationService.createInvitation(
                        tripId,
                        TripAuthentication.currentUserId(authentication),
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public List<TripInvitationResponse> getInvitations(
            @PathVariable String tripId,
            Authentication authentication) {

        return invitationService.getInvitations(
                tripId,
                TripAuthentication.currentUserId(authentication)
        );
    }
}
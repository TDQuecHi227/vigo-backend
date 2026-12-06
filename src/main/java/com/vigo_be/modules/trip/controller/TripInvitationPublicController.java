package com.vigo_be.modules.trip.controller;

import com.vigo_be.modules.trip.dto.request.TripInvitationTokenRequest;
import com.vigo_be.modules.trip.dto.response.AcceptTripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationPreviewResponse;
import com.vigo_be.modules.trip.service.TripInvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trip-invitations")
@RequiredArgsConstructor
public class TripInvitationPublicController {

    private final TripInvitationService invitationService;

    @PostMapping("/preview")
    public TripInvitationPreviewResponse previewInvitation(
            @Valid @RequestBody TripInvitationTokenRequest request,
            Authentication authentication) {

        String currentUserId = authentication != null && authentication.isAuthenticated()
                ? TripAuthentication.currentUserId(authentication)
                : null;

        return invitationService.previewInvitation(request.getToken(), currentUserId);
    }

    @PostMapping("/accept")
    public AcceptTripInvitationResponse acceptInvitation(
            @Valid @RequestBody TripInvitationTokenRequest request,
            Authentication authentication) {

        return invitationService.acceptInvitation(
                request.getToken(),
                TripAuthentication.currentUserId(authentication)
        );
    }
}

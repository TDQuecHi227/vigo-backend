package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.trip.access.TripInvitationAccess;
import com.vigo_be.modules.trip.dto.request.CreateTripInvitationRequest;
import com.vigo_be.modules.trip.dto.response.CreateTripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import com.vigo_be.modules.trip.repository.TripInvitationWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class TripInvitationService {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final TripInvitationWriteRepository invitationWrites;

    private final TripInvitationAccess invitationAccess;
    private final TripInvitationTokenService tokenService;
    private final TripInvitationSettings settings;
    private final TripMapper tripMapper;

    private final MongoTransactionManager mongoTransactionManager;
    private final ObjectProvider<TripInvitationMailGateway> mailGateways;

    public CreateTripInvitationResponse createInvitation(
            String tripId,
            String currentUserId,
            CreateTripInvitationRequest request) {

        TripInvitationMailGateway mailGateway =
                mailGateways.getIfAvailable();

        TransactionTemplate transaction =
                new TransactionTemplate(mongoTransactionManager);

        CreatedInvitation created = transaction.execute(status ->
                createInTransaction(
                        tripId,
                        currentUserId,
                        request,
                        mailGateway != null
                )
        );

        if (created == null) {
            throw new IllegalStateException(
                    "Invitation creation returned no result"
            );
        }

        // execute() đã commit thành công trước khi gửi mail.
        if (created.invitation.getType() == TripInvitationType.EMAIL) {
            sendEmail(created, mailGateway);
        }

        CreateTripInvitationResponse response =
                new CreateTripInvitationResponse();

        response.setInvitation(
                toResponse(created.invitation, Instant.now())
        );

        if (created.invitation.getType() == TripInvitationType.LINK) {
            response.setInvitationUrl(created.invitationUrl);
        }

        return response;
    }

    private CreatedInvitation createInTransaction(
            String tripId,
            String currentUserId,
            CreateTripInvitationRequest request,
            boolean emailAvailable) {

        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId actorId = TripIds.parse(currentUserId, "User ID");

        Trip trip = findTrip(id);
        invitationAccess.requireCanInvite(id, actorId);

        if (request.getType() == TripInvitationType.EMAIL
                && !emailAvailable) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Email invitations are currently unavailable"
            );
        }

        Instant now = Instant.now();
        Instant expiresAt = settings.resolveExpiresAt(
                request.getExpiresAt(),
                now
        );

        if (request.getType() == TripInvitationType.EMAIL) {
            requireEmailCanBeInvited(trip, request.getEmail(), now);
        }

        String token = tokenService.generateToken();
        String invitationUrl = settings.createInvitationUrl(token);

        TripInvitation invitation = new TripInvitation();
        invitation.setId(new ObjectId());
        invitation.setType(request.getType());
        invitation.setEmail(request.getEmail());
        invitation.setTokenHash(tokenService.hashToken(token));
        invitation.setRole(request.getRole());
        invitation.setCreatedBy(actorId);
        invitation.setCreatedAt(now);
        invitation.setExpiresAt(expiresAt);
        invitation.setStatus(TripInvitationStatus.ACTIVE);

        invitation.setEmailDeliveryStatus(
                request.getType() == TripInvitationType.EMAIL
                        ? EmailDeliveryStatus.PENDING
                        : EmailDeliveryStatus.NOT_APPLICABLE
        );

        if (!invitationWrites.append(id, invitation, now)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Trip not found"
            );
        }

        return new CreatedInvitation(
                id,
                trip.getName(),
                invitation,
                invitationUrl
        );
    }

    public List<TripInvitationResponse> getInvitations(
            String tripId,
            String currentUserId) {

        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId actorId = TripIds.parse(currentUserId, "User ID");

        Trip trip = findTrip(id);
        TripMember actor =
                invitationAccess.requireCanInvite(id, actorId);

        Instant now = Instant.now();

        return invitationsOf(trip).stream()
                .filter(invitation ->
                        invitationAccess.canManage(actor, invitation))
                .map(invitation -> toResponse(invitation, now))
                .toList();
    }

    private void requireEmailCanBeInvited(
            Trip trip,
            String email,
            Instant now) {

        userRepository.findByEmail(email).ifPresent(user -> {
            if (tripMemberRepository.existsByTripIdAndUserId(
                    trip.getId(),
                    user.getId())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "This user is already a trip member"
                );
            }
        });

        boolean alreadyInvited = invitationsOf(trip).stream()
                .anyMatch(invitation ->
                        invitation.getType() == TripInvitationType.EMAIL
                        && email.equals(invitation.getEmail())
                        && invitation.getStatus()
                                == TripInvitationStatus.ACTIVE
                        && invitation.getExpiresAt() != null
                        && invitation.getExpiresAt().isAfter(now));

        if (alreadyInvited) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An active invitation already exists for this email"
            );
        }
    }

    private void sendEmail(
            CreatedInvitation created,
            TripInvitationMailGateway mailGateway) {

        TripInvitation invitation = created.invitation;

        EmailDeliveryStatus deliveryStatus;
        Instant lastSentAt;

        try {
            mailGateway.sendInvitation(
                    invitation.getEmail(),
                    created.tripName,
                    invitation.getRole(),
                    invitation.getExpiresAt(),
                    created.invitationUrl
            );

            deliveryStatus = EmailDeliveryStatus.SENT;
            lastSentAt = Instant.now();
        } catch (RuntimeException ex) {
                log.warn(
                        "Invitation email failed: invitationId={}, errorType={}",
                        invitation.getId(),
                        ex.getClass().getSimpleName()
                );
                deliveryStatus = EmailDeliveryStatus.FAILED;
                lastSentAt = null;
        }

        boolean updated = invitationWrites.updateEmailDelivery(
                created.tripId,
                invitation.getId(),
                invitation.getTokenHash(),
                deliveryStatus,
                lastSentAt
        );

        if (!updated) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invitation changed; reload its current status"
            );
        }

        invitation.setEmailDeliveryStatus(deliveryStatus);
        invitation.setLastSentAt(lastSentAt);
    }

    private TripInvitationResponse toResponse(
            TripInvitation invitation,
            Instant now) {

        TripInvitationResponse response =
                tripMapper.toResponse(invitation);

        if (invitation.getStatus() == TripInvitationStatus.ACTIVE
                && (invitation.getExpiresAt() == null
                    || !invitation.getExpiresAt().isAfter(now))) {
            response.setStatus(TripInvitationStatus.EXPIRED);
        }

        return response;
    }

    private List<TripInvitation> invitationsOf(Trip trip) {
        return trip.getInvitations() == null
                ? List.of()
                : trip.getInvitations();
    }

    private Trip findTrip(ObjectId tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Trip not found"
                ));
    }

    @RequiredArgsConstructor
    private static final class CreatedInvitation {

        private final ObjectId tripId;
        private final String tripName;
        private final TripInvitation invitation;
        private final String invitationUrl;
    }
}
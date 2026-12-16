package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.mongodb.MongoException;
import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.access.TripInvitationAccess;
import com.vigo_be.modules.trip.dto.request.CreateTripInvitationRequest;
import com.vigo_be.modules.trip.dto.response.AcceptTripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.CreateTripInvitationResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationPreviewResponse;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import com.vigo_be.modules.trip.repository.TripInvitationWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class TripInvitationService {

    public static final int MAX_TRIP_MEMBERS = 15;

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final TripInvitationWriteRepository invitationWrites;

    private final TripInvitationAccess invitationAccess;
    private final TripInvitationTokenService tokenService;
    private final TripInvitationSettings settings;
    private final TripMapper tripMapper;
    private final TripCollaborationGuard collaborationGuard;
    private final TripEventPublisher events;

    private final MongoTransactionManager mongoTransactionManager;
    private final ObjectProvider<TripInvitationMailGateway> mailGateways;

    public CreateTripInvitationResponse createInvitation(
            String tripId,
            String currentUserId,
            CreateTripInvitationRequest request) {

        TripInvitationMailGateway mailGateway =
                mailGateways.getIfAvailable();

        CreatedInvitation created = executeInvitationTransaction(status ->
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
        requireAvailableMemberSlot(id);

        if (request.getType() == TripInvitationType.EMAIL
                && !emailAvailable) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Email invitations are currently unavailable"
            );
        }

        Instant now = Instant.now();
        Instant expiresAt = settings.expiresAt(now);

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

        // Luồng tham gia cũng ghi document Trip. Nếu thành viên thay đổi
        // sau snapshot dùng để đếm chỗ, MongoDB hủy giao dịch bị xung đột.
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
                invitationAccess.requireCanListInvitations(id, actorId);

        Instant now = Instant.now();

        return invitationsOf(trip).stream()
                .filter(invitation ->
                        invitationAccess.canManage(actor, invitation))
                .map(invitation -> toResponse(invitation, now))
                .toList();
    }

    public TripInvitationPreviewResponse previewInvitation(
            String rawToken,
            String optionalCurrentUserId) {

        String tokenHash = tokenService.hashToken(rawToken);
        Trip trip = findTripByTokenHash(tokenHash);
        TripInvitation invitation = findInvitationByTokenHash(trip, tokenHash);

        Instant now = Instant.now();
        TripInvitationStatus effectiveStatus = resolveEffectiveStatus(invitation, now);

        long memberCount = tripMemberRepository.countByTripId(trip.getId());
        String inviterName = invitation.getCreatedBy() == null
                ? null
                : userRepository.findById(invitation.getCreatedBy())
                        .map(User::getDisplayName)
                        .orElse(null);

        boolean alreadyMember = false;
        if (optionalCurrentUserId != null && !optionalCurrentUserId.isBlank()) {
            ObjectId actorId = TripIds.parse(optionalCurrentUserId, "User ID");
            alreadyMember = tripMemberRepository.existsByTripIdAndUserId(trip.getId(), actorId);
        }

        TripInvitationPreviewResponse response = new TripInvitationPreviewResponse();
        response.setTripId(trip.getId().toHexString());
        response.setTripName(trip.getName());
        response.setDestination(trip.getDestination());
        response.setStartDate(trip.getStartDate());
        response.setEndDate(trip.getEndDate());
        response.setEstimatedBudget(trip.getEstimatedBudget());
        response.setRole(invitation.getRole());
        response.setType(invitation.getType());
        response.setStatus(effectiveStatus);
        response.setExpiresAt(invitation.getExpiresAt());
        response.setMemberCount(memberCount);
        response.setMaxMembers(MAX_TRIP_MEMBERS);
        response.setInviterName(inviterName);
        response.setAlreadyMember(alreadyMember);
        return response;
    }

    public AcceptTripInvitationResponse acceptInvitation(
            String rawToken,
            String currentUserId) {

        ObjectId actorId = TripIds.parse(currentUserId, "User ID");
        String tokenHash = tokenService.hashToken(rawToken);

        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy người dùng"
                ));

        AcceptTripInvitationResponse result = executeInvitationTransaction(status ->
                acceptInTransaction(tokenHash, actor)
        );

        if (result == null) {
            throw new IllegalStateException("Invitation acceptance returned no result");
        }

        return result;
    }

    private <T> T executeInvitationTransaction(TransactionCallback<T> callback) {
        try {
            return new TransactionTemplate(mongoTransactionManager).execute(callback);
        } catch (RuntimeException exception) {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(exception);
            if (cause instanceof MongoException mongoException
                    && mongoException.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Chuyến đi đang được cập nhật. Vui lòng tải lại và thử lại.", exception);
            }
            throw exception;
        }
    }

    private AcceptTripInvitationResponse acceptInTransaction(
            String tokenHash,
            User actor) {

        Trip initialTrip = findTripByTokenHash(tokenHash);
        collaborationGuard.acquire(initialTrip.getId());

        Trip trip = findTrip(initialTrip.getId());
        TripInvitation invitation = findInvitationByTokenHash(trip, tokenHash);
        Instant now = Instant.now();

        TripInvitationStatus effectiveStatus = resolveEffectiveStatus(invitation, now);
        if (effectiveStatus == TripInvitationStatus.REVOKED) {
            throw new ResponseStatusException(HttpStatus.GONE, "Lời mời đã bị thu hồi");
        }
        if (effectiveStatus == TripInvitationStatus.CONSUMED) {
            throw new ResponseStatusException(HttpStatus.GONE, "Lời mời đã được sử dụng");
        }
        if (effectiveStatus == TripInvitationStatus.EXPIRED) {
            throw new ResponseStatusException(HttpStatus.GONE, "Lời mời đã hết hạn");
        }
        if (effectiveStatus != TripInvitationStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lời mời không hợp lệ");
        }

        if (invitation.getType() == TripInvitationType.EMAIL) {
            if (actor.getEmail() == null
                    || invitation.getEmail() == null
                    || !actor.getEmail().equalsIgnoreCase(invitation.getEmail())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Lời mời này được gửi cho một địa chỉ email khác"
                );
            }
        }

        var existingMember = tripMemberRepository.findByTripIdAndUserId(trip.getId(), actor.getId());
        if (existingMember.isPresent()) {
            AcceptTripInvitationResponse response = new AcceptTripInvitationResponse();
            response.setTripId(trip.getId().toHexString());
            response.setTripName(trip.getName());
            response.setMember(tripMapper.toResponse(existingMember.get()));
            response.setAlreadyMember(true);
            return response;
        }

        requireAvailableMemberSlot(trip.getId());

        TripRole assignedRole = invitation.getRole() == TripRole.VIEWER
                ? TripRole.VIEWER
                : TripRole.MEMBER;

        TripMember newMember = new TripMember();
        newMember.setTripId(trip.getId());
        newMember.setUserId(actor.getId());
        newMember.setRole(assignedRole);
        newMember.setJoinedAt(now);
        TripMember savedMember = tripMemberRepository.save(newMember);

        if (invitation.getType() == TripInvitationType.EMAIL) {
            if (!invitationWrites.markConsumed(trip.getId(), invitation.getId(), tokenHash, now)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Trạng thái lời mời đã thay đổi, vui lòng thử lại"
                );
            }
        }

        long eventVersion = trip.getCollaborationVersion() != null && trip.getCollaborationVersion() >= 1
                ? trip.getCollaborationVersion()
                : 1L;
        events.publishAfterCommit(new TripEvent(
                UUID.randomUUID().toString(),
                TripEvent.EventType.MEMBERSHIP_UPDATED,
                trip.getId().toHexString(),
                savedMember.getId().toHexString(),
                null,
                TripEvent.Action.MEMBER_JOINED,
                eventVersion,
                now,
                List.of(),
                List.of(),
                List.of()
        ));

        AcceptTripInvitationResponse response = new AcceptTripInvitationResponse();
        response.setTripId(trip.getId().toHexString());
        response.setTripName(trip.getName());
        response.setMember(tripMapper.toResponse(savedMember));
        response.setAlreadyMember(false);
        return response;
    }

    private void requireAvailableMemberSlot(ObjectId tripId) {
        if (tripMemberRepository.countByTripId(tripId) >= MAX_TRIP_MEMBERS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Chuyến đi đã đạt tối đa " + MAX_TRIP_MEMBERS + " thành viên");
        }
    }

    private Trip findTripByTokenHash(String tokenHash) {
        return tripRepository.findByInvitations_TokenHash(tokenHash)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Lời mời không tồn tại"
                ));
    }

    private TripInvitation findInvitationByTokenHash(Trip trip, String tokenHash) {
        return invitationsOf(trip).stream()
                .filter(inv -> tokenHash.equals(inv.getTokenHash()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Lời mời không tồn tại"
                ));
    }

    private TripInvitationStatus resolveEffectiveStatus(
            TripInvitation invitation,
            Instant now) {

        if (invitation.getStatus() == TripInvitationStatus.ACTIVE
                && (invitation.getExpiresAt() == null
                    || !invitation.getExpiresAt().isAfter(now))) {
            return TripInvitationStatus.EXPIRED;
        }
        return invitation.getStatus();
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

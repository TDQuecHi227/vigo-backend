package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.access.TripInvitationAccess;
import com.vigo_be.modules.trip.dto.request.CreateTripInvitationRequest;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.model.embedded.TripInvitation;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.EmailDeliveryStatus;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import com.vigo_be.modules.trip.repository.TripInvitationWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripInvitationServiceTest {

    private static final String TRIP = "64b0000000000000000000c1";
    private static final String ACTOR = "64b0000000000000000000c2";
    private static final ObjectId TRIP_ID = new ObjectId(TRIP);
    private static final ObjectId ACTOR_ID = new ObjectId(ACTOR);

    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @Mock private UserRepository users;
    @Mock private TripInvitationWriteRepository invitationWrites;
    @Mock private TripInvitationAccess invitationAccess;
    @Mock private TripMapper mapper;
    @Mock private TripCollaborationGuard guard;
    @Mock private TripEventPublisher events;
    @Mock private MongoTransactionManager transactionManager;
    @Mock private ObjectProvider<TripInvitationMailGateway> mailGateways;
    @Mock private TripInvitationMailGateway mailGateway;

    private TripInvitationService service;

    @BeforeEach
    void setUp() {
        TripInvitationSettings settings = new TripInvitationSettings("http://localhost:5173/join-trip");
        service = new TripInvitationService(trips, members, users, invitationWrites, invitationAccess,
                new TripInvitationTokenService(), settings, mapper, guard, events,
                transactionManager, mailGateways);
        org.mockito.Mockito.lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void createsLinkInvitationAndReturnsItsOneTimeUrl() {
        when(mailGateways.getIfAvailable()).thenReturn(null);
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        // requireCanInvite chỉ kiểm tra quyền; nếu mock không throw thì quyền được chấp nhận.
        when(invitationWrites.append(any(ObjectId.class), any(), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(any(com.vigo_be.modules.trip.model.embedded.TripInvitation.class)))
                .thenReturn(new TripInvitationResponse());

        CreateTripInvitationRequest request = new CreateTripInvitationRequest();
        request.setType(TripInvitationType.LINK);
        request.setRole(TripMember.TripRole.MEMBER);

        var response = service.createInvitation(TRIP, ACTOR, request);

        assertNotNull(response.getInvitation());
        assertNotNull(response.getInvitationUrl());
        verify(invitationWrites).append(any(ObjectId.class), any(), any(Instant.class));
    }

    @Test
    void doesNotWriteInvitationWhenCallerIsDenied() {
        when(mailGateways.getIfAvailable()).thenReturn(null);
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(new Trip()));
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN))
                .when(invitationAccess).requireCanInvite(TRIP_ID, ACTOR_ID);

        CreateTripInvitationRequest request = new CreateTripInvitationRequest();
        request.setType(TripInvitationType.LINK);

        assertThrows(ResponseStatusException.class,
                () -> service.createInvitation(TRIP, ACTOR, request));
        verify(invitationWrites, never()).append(any(ObjectId.class), any(), any(Instant.class));
    }

    @Test
    void acceptsActiveLinkInvitationAndAddsMemberToTrip() {
        TripInvitationTokenService tokens = new TripInvitationTokenService();
        String rawToken = tokens.generateToken();
        String tokenHash = tokens.hashToken(rawToken);
        User actor = new User();
        actor.setId(new ObjectId("64b0000000000000000000c3"));
        TripInvitation invitation = invitation(tokenHash, TripInvitationType.LINK, TripMember.TripRole.MEMBER);
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        trip.setInvitations(java.util.List.of(invitation));
        when(users.findById(actor.getId())).thenReturn(Optional.of(actor));
        when(trips.findByInvitations_TokenHash(tokenHash)).thenReturn(Optional.of(trip));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(members.findByTripIdAndUserId(TRIP_ID, actor.getId())).thenReturn(Optional.empty());
        when(members.countByTripId(TRIP_ID)).thenReturn(2L);
        when(members.save(any(TripMember.class))).thenAnswer(invocation -> {
            TripMember saved = invocation.getArgument(0);
            saved.setId(new ObjectId("64b0000000000000000000c4"));
            return saved;
        });
        when(mapper.toResponse(any(TripMember.class)))
                .thenReturn(new com.vigo_be.modules.trip.dto.response.TripMemberResponse());

        var response = service.acceptInvitation(rawToken, actor.getId().toHexString());

        assertEquals(TRIP, response.getTripId());
        assertEquals("Da Nang trip", response.getTripName());
        assertEquals(false, response.isAlreadyMember());
        verify(members).save(any(TripMember.class));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void doesNotAddMemberTwiceWhenInvitationIsAcceptedByExistingMember() {
        TripInvitationTokenService tokens = new TripInvitationTokenService();
        String rawToken = tokens.generateToken();
        String tokenHash = tokens.hashToken(rawToken);
        User actor = new User();
        actor.setId(new ObjectId("64b0000000000000000000c3"));
        TripInvitation invitation = invitation(tokenHash, TripInvitationType.LINK, TripMember.TripRole.VIEWER);
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        trip.setInvitations(java.util.List.of(invitation));
        TripMember existing = new TripMember();
        existing.setId(new ObjectId("64b0000000000000000000c4"));
        existing.setTripId(TRIP_ID);
        existing.setUserId(actor.getId());
        existing.setRole(TripMember.TripRole.MEMBER);
        when(users.findById(actor.getId())).thenReturn(Optional.of(actor));
        when(trips.findByInvitations_TokenHash(tokenHash)).thenReturn(Optional.of(trip));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(members.findByTripIdAndUserId(TRIP_ID, actor.getId())).thenReturn(Optional.of(existing));
        when(mapper.toResponse(existing)).thenReturn(new com.vigo_be.modules.trip.dto.response.TripMemberResponse());

        var response = service.acceptInvitation(rawToken, actor.getId().toHexString());

        assertEquals(true, response.isAlreadyMember());
        verify(members, never()).save(any(TripMember.class));
        verify(events, never()).publishAfterCommit(any());
    }

    @Test
    void sendsEmailInvitationAndRecordsSuccessfulDelivery() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        when(mailGateways.getIfAvailable()).thenReturn(mailGateway);
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(invitationWrites.append(any(ObjectId.class), any(), any(Instant.class))).thenReturn(true);
        when(invitationWrites.updateEmailDelivery(any(ObjectId.class), any(ObjectId.class), any(),
                org.mockito.ArgumentMatchers.eq(EmailDeliveryStatus.SENT), any(Instant.class))).thenReturn(true);
        when(mapper.toResponse(any(TripInvitation.class))).thenReturn(new TripInvitationResponse());
        CreateTripInvitationRequest request = emailRequest();

        service.createInvitation(TRIP, ACTOR, request);

        verify(mailGateway).sendInvitation(org.mockito.ArgumentMatchers.eq("invitee@example.com"),
                org.mockito.ArgumentMatchers.eq("Da Nang trip"),
                org.mockito.ArgumentMatchers.eq(TripMember.TripRole.MEMBER), any(Instant.class), any());
        verify(invitationWrites).updateEmailDelivery(any(ObjectId.class), any(ObjectId.class), any(),
                org.mockito.ArgumentMatchers.eq(EmailDeliveryStatus.SENT), any(Instant.class));
    }

    @Test
    void keepsInvitationWhenEmailDeliveryFailsAndRecordsFailure() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        when(mailGateways.getIfAvailable()).thenReturn(mailGateway);
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(invitationWrites.append(any(ObjectId.class), any(), any(Instant.class))).thenReturn(true);
        when(invitationWrites.updateEmailDelivery(any(ObjectId.class), any(ObjectId.class), any(),
                org.mockito.ArgumentMatchers.eq(EmailDeliveryStatus.FAILED), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(true);
        doThrow(new IllegalStateException("mail provider unavailable")).when(mailGateway)
                .sendInvitation(any(), any(), any(), any(), any());
        when(mapper.toResponse(any(TripInvitation.class))).thenReturn(new TripInvitationResponse());

        service.createInvitation(TRIP, ACTOR, emailRequest());

        verify(invitationWrites).append(any(ObjectId.class), any(), any(Instant.class));
        verify(invitationWrites).updateEmailDelivery(any(ObjectId.class), any(ObjectId.class), any(),
                org.mockito.ArgumentMatchers.eq(EmailDeliveryStatus.FAILED), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void listsOnlyInvitationsCallerCanManageAndShowsExpiredStatus() {
        TripInvitation expired = invitation("expired-hash", TripInvitationType.LINK, TripMember.TripRole.MEMBER);
        expired.setExpiresAt(Instant.now().minusSeconds(1));
        TripInvitation hidden = invitation("hidden-hash", TripInvitationType.LINK, TripMember.TripRole.VIEWER);
        hidden.setStatus(com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus.REVOKED);
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setInvitations(java.util.List.of(expired, hidden));
        TripMember actor = new TripMember();
        TripInvitationResponse mapped = new TripInvitationResponse();
        mapped.setStatus(com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus.ACTIVE);
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(invitationAccess.requireCanListInvitations(TRIP_ID, ACTOR_ID)).thenReturn(actor);
        when(invitationAccess.canManage(actor, expired)).thenReturn(true);
        when(invitationAccess.canManage(actor, hidden)).thenReturn(false);
        when(mapper.toResponse(expired)).thenReturn(mapped);

        var result = service.getInvitations(TRIP, ACTOR);

        assertEquals(1, result.size());
        assertEquals(com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus.EXPIRED,
                result.getFirst().getStatus());
        verify(mapper, never()).toResponse(hidden);
    }

    @Test
    void previewsActiveInvitationAndReportsExistingMemberAndInviter() {
        String rawToken = new TripInvitationTokenService().generateToken();
        String tokenHash = new TripInvitationTokenService().hashToken(rawToken);
        ObjectId inviterId = new ObjectId("64b0000000000000000000ca");
        User inviter = new User();
        inviter.setId(inviterId);
        inviter.setDisplayName("Trip organizer");
        TripInvitation invitation = invitation(tokenHash, TripInvitationType.LINK, TripMember.TripRole.VIEWER);
        invitation.setCreatedBy(inviterId);
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setName("Da Nang trip");
        trip.setInvitations(java.util.List.of(invitation));
        when(trips.findByInvitations_TokenHash(tokenHash)).thenReturn(Optional.of(trip));
        when(members.countByTripId(TRIP_ID)).thenReturn(4L);
        when(members.existsByTripIdAndUserId(TRIP_ID, ACTOR_ID)).thenReturn(true);
        when(users.findById(inviterId)).thenReturn(Optional.of(inviter));

        var response = service.previewInvitation(rawToken, ACTOR);

        assertEquals("Da Nang trip", response.getTripName());
        assertEquals(TripMember.TripRole.VIEWER, response.getRole());
        assertEquals(4L, response.getMemberCount());
        assertEquals("Trip organizer", response.getInviterName());
        assertEquals(true, response.isAlreadyMember());
    }

    private CreateTripInvitationRequest emailRequest() {
        CreateTripInvitationRequest request = new CreateTripInvitationRequest();
        request.setType(TripInvitationType.EMAIL);
        request.setEmail("  Invitee@Example.com  ");
        request.setRole(TripMember.TripRole.MEMBER);
        return request;
    }

    private TripInvitation invitation(String tokenHash, TripInvitationType type, TripMember.TripRole role) {
        TripInvitation invitation = new TripInvitation();
        invitation.setId(new ObjectId("64b0000000000000000000c5"));
        invitation.setType(type);
        invitation.setRole(role);
        invitation.setTokenHash(tokenHash);
        invitation.setStatus(com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationStatus.ACTIVE);
        invitation.setExpiresAt(Instant.now().plusSeconds(3600));
        return invitation;
    }
}

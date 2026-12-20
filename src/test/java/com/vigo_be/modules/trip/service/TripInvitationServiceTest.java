package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.access.TripInvitationAccess;
import com.vigo_be.modules.trip.dto.request.CreateTripInvitationRequest;
import com.vigo_be.modules.trip.dto.response.TripInvitationResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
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

    private TripInvitationService service;

    @BeforeEach
    void setUp() {
        TripInvitationSettings settings = new TripInvitationSettings("http://localhost:5173/join-trip");
        service = new TripInvitationService(trips, members, users, invitationWrites, invitationAccess,
                new TripInvitationTokenService(), settings, mapper, guard, events,
                transactionManager, mailGateways);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        when(mailGateways.getIfAvailable()).thenReturn(null);
    }

    @Test
    void createsLinkInvitationAndReturnsItsOneTimeUrl() {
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
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(new Trip()));
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN))
                .when(invitationAccess).requireCanInvite(TRIP_ID, ACTOR_ID);

        CreateTripInvitationRequest request = new CreateTripInvitationRequest();
        request.setType(TripInvitationType.LINK);

        assertThrows(ResponseStatusException.class,
                () -> service.createInvitation(TRIP, ACTOR, request));
        verify(invitationWrites, never()).append(any(ObjectId.class), any(), any(Instant.class));
    }
}

package com.vigo_be.modules.interaction.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.AddVoteOptionRequest;
import com.vigo_be.modules.interaction.dto.request.CastBallotRequest;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.repository.VoteWriteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VoteServiceTest {

    @Mock private VoteRepository votes;
    @Mock private VoteWriteRepository writes;
    @Mock private VoteAccessService access;
    @Mock private VoteViewService views;
    @Mock private VoteRequestService requests;
    @Mock private TripEventPublisher events;
    @InjectMocks private VoteService service;

    @Test
    void rejectsInvalidTripIdBeforeListingOrCheckingAccess() {
        assertThrows(InteractionException.class,
                () -> service.listVotes("bad-trip", "64b000000000000000000081", "64b000000000000000000082"));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }

    @Test
    void rejectsMalformedPlaceIdBeforeWritingVoteOption() {
        AddVoteOptionRequest request = new AddVoteOptionRequest();
        request.setPlaceId("not-an-object-id");

        assertThrows(InteractionException.class, () -> service.addOption(
                "64b000000000000000000081", "64b000000000000000000082",
                "64b000000000000000000083", "request-key", request));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }

    @Test
    void rejectsMalformedActorBeforeCastingBallot() {
        CastBallotRequest request = new CastBallotRequest();
        request.setOptionId("64b000000000000000000084");

        assertThrows(InteractionException.class, () -> service.castBallot(
                "64b000000000000000000081", "64b000000000000000000082", "bad-user", request));
        verifyNoInteractions(votes, writes, access, views, requests, events);
    }
}

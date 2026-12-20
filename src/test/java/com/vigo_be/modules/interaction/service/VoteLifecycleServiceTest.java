package com.vigo_be.modules.interaction.service;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.VoteVersionRequest;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.repository.VoteLifecycleWriteRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VoteLifecycleServiceTest {

    @Mock private VoteRepository votes;
    @Mock private VoteLifecycleWriteRepository writes;
    @Mock private VoteAccessService access;
    @Mock private VoteViewService views;
    @Mock private VoteRequestService requests;
    @Mock private TripEventPublisher events;
    @InjectMocks private VoteLifecycleService service;

    @Test
    void rejectsInvalidTripIdBeforeReadingOrWritingVote() {
        VoteVersionRequest request = new VoteVersionRequest();
        request.setExpectedVersion(1L);

        assertThrows(InteractionException.class,
                () -> service.close("bad-trip", "64b0000000000000000000b1",
                        "64b0000000000000000000b2", "idempotency-key", request));

        verifyNoInteractions(votes, writes, access, views, events);
    }

    @Test
    void rejectsMissingExpectedVersionBeforeAccessOrVoteLookup() {
        VoteVersionRequest request = new VoteVersionRequest();

        assertThrows(InteractionException.class,
                () -> service.close("64b0000000000000000000b1", "64b0000000000000000000b2",
                        "64b0000000000000000000b3", "idempotency-key", request));

        verifyNoInteractions(votes, writes, access, views, events);
    }
}

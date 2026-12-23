package com.vigo_be.modules.interaction.service;

import java.util.Optional;

import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.CreateCommentRequest;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.CommentWriteRepository;
import com.vigo_be.modules.interaction.service.contract.ItineraryAccess;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    @Mock private CommentRepository comments;
    @Mock private CommentWriteRepository writes;
    @Mock private TripMemberRepository members;
    @Mock private UserRepository users;
    @Mock private InteractionMapper mapper;
    @Mock private TripEventPublisher events;
    @Mock private ItineraryAccess itinerary;
    @Mock private TripCollaborationGuard guard;

    private CommentService service() {
        return new CommentService(comments, writes, members, users, mapper, events,
                Optional.of(itinerary), Optional.of(guard));
    }

    @Test
    void rejectsBlankCommentBeforeAccessOrPersistence() {
        CreateCommentRequest request = new CreateCommentRequest();
        request.setContent("  \n ");

        assertThrows(InteractionException.class, () -> service().createComment(
                "64b000000000000000000061", "64b000000000000000000062",
                "64b000000000000000000063", request));

        verifyNoInteractions(comments, writes, members, users, itinerary, guard, events);
    }

    @Test
    void rejectsCommentLongerThanTwoThousandCharactersBeforeAccess() {
        CreateCommentRequest request = new CreateCommentRequest();
        request.setContent("c".repeat(2001));

        assertThrows(InteractionException.class, () -> service().createComment(
                "64b000000000000000000061", "64b000000000000000000062",
                "64b000000000000000000063", request));

        verifyNoInteractions(comments, writes, members, users, itinerary, guard, events);
    }

    @Test
    void rejectsInvalidPageSizeBeforeMemberLookup() {
        assertThrows(InteractionException.class, () -> service().listComments(
                "64b000000000000000000061", "64b000000000000000000062",
                "64b000000000000000000063", 0, 101));
        verifyNoInteractions(comments, writes, members, users, itinerary, guard, events);
    }
}

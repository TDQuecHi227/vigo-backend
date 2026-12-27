package com.vigo_be.modules.interaction.service;

import java.util.Optional;
import java.util.List;
import java.time.Instant;
import org.bson.types.ObjectId;
import org.springframework.data.domain.PageImpl;
import com.vigo_be.modules.interaction.dto.request.UpdateCommentRequest;
import com.vigo_be.modules.interaction.dto.response.CommentResponse;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.user.model.User;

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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    private static final String TRIP_ID = "64b000000000000000000061";
    private static final String ITEM_ID = "64b000000000000000000062";
    private static final String USER_ID = "64b000000000000000000063";
    private static final String MEMBER_ID = "64b000000000000000000064";
    private static final String COMMENT_ID = "64b000000000000000000065";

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

    @Test
    void createsTrimmedCommentForWritableMemberAndPublishesEvent() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        User author = new User();
        author.setId(new ObjectId(USER_ID));
        CreateCommentRequest request = new CreateCommentRequest();
        request.setContent("  Nice place!  ");
        CommentResponse expected = new CommentResponse();
        when(members.findByTripIdAndUserId(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(Optional.of(member));
        when(itinerary.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(users.findById(new ObjectId(USER_ID))).thenReturn(Optional.of(author));
        when(mapper.toCommentResponse(any(Comment.class), eq(member), eq(author))).thenReturn(expected);

        CommentResponse response = service().createComment(TRIP_ID, ITEM_ID, USER_ID, request);

        assertEquals(expected, response);
        var saved = org.mockito.ArgumentCaptor.forClass(Comment.class);
        verify(comments).insert(saved.capture());
        assertEquals("Nice place!", saved.getValue().getContent());
        assertEquals(1L, saved.getValue().getVersion());
        verify(guard).acquire(new ObjectId(TRIP_ID));
        verify(events).publishAfterCommit(any());
    }

    @Test
    void listsEmptyCommentPageAfterMembershipAndItemChecks() {
        TripMember member = member(TripMember.TripRole.VIEWER);
        when(members.findByTripIdAndUserId(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(Optional.of(member));
        when(itinerary.requireReadableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(comments.findByTripIdAndItemId(eq(new ObjectId(TRIP_ID)), eq(new ObjectId(ITEM_ID)), any()))
                .thenReturn(new PageImpl<>(List.of()));

        var result = service().listComments(TRIP_ID, ITEM_ID, USER_ID, 0, 20);

        assertEquals(0, result.getTotalElements());
        assertEquals(0, result.getContent().size());
        verify(comments).findByTripIdAndItemId(eq(new ObjectId(TRIP_ID)), eq(new ObjectId(ITEM_ID)), any());
    }

    @Test
    void deletesOwnCommentAtExpectedVersionAndPublishesDeleteEvent() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        Comment comment = comment();
        when(members.findByTripIdAndUserId(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(Optional.of(member));
        when(comments.findByIdAndTripId(new ObjectId(COMMENT_ID), new ObjectId(TRIP_ID)))
                .thenReturn(Optional.of(comment));
        when(itinerary.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(writes.delete(comment, 2L)).thenReturn(true);

        service().deleteComment(TRIP_ID, COMMENT_ID, USER_ID, 2L);

        verify(writes).delete(comment, 2L);
        verify(events).publishAfterCommit(any());
    }

    @Test
    void rejectsCommentUpdateWhenAtomicWriteFindsAConcurrentChange() {
        TripMember member = member(TripMember.TripRole.MEMBER);
        Comment comment = comment();
        UpdateCommentRequest request = new UpdateCommentRequest();
        request.setExpectedVersion(2L);
        request.setContent("updated");
        User author = new User();
        author.setId(new ObjectId(USER_ID));
        when(members.findByTripIdAndUserId(new ObjectId(TRIP_ID), new ObjectId(USER_ID)))
                .thenReturn(Optional.of(member));
        when(comments.findByIdAndTripId(new ObjectId(COMMENT_ID), new ObjectId(TRIP_ID)))
                .thenReturn(Optional.of(comment));
        when(itinerary.requireWritableItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), new ObjectId(USER_ID)))
                .thenReturn(new InteractionItem(new ObjectId(TRIP_ID), new ObjectId(ITEM_ID), null, 1L));
        when(users.findById(new ObjectId(USER_ID))).thenReturn(Optional.of(author));
        when(mapper.toCommentResponse(comment, member, author)).thenReturn(new CommentResponse());
        when(writes.updateContent(eq(comment), eq(2L), eq("updated"), any(Instant.class))).thenReturn(null);

        assertThrows(InteractionException.class,
                () -> service().updateComment(TRIP_ID, COMMENT_ID, USER_ID, request));

        verify(writes).updateContent(eq(comment), eq(2L), eq("updated"), any(Instant.class));
        verify(events, org.mockito.Mockito.never()).publishAfterCommit(any());
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId(MEMBER_ID));
        member.setTripId(new ObjectId(TRIP_ID));
        member.setUserId(new ObjectId(USER_ID));
        member.setRole(role);
        return member;
    }

    private Comment comment() {
        Comment comment = new Comment();
        comment.setId(new ObjectId(COMMENT_ID));
        comment.setTripId(new ObjectId(TRIP_ID));
        comment.setItemId(new ObjectId(ITEM_ID));
        comment.setMemberId(new ObjectId(MEMBER_ID));
        comment.setVersion(2L);
        comment.setContent("original");
        return comment;
    }
}

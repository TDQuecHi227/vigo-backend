package com.vigo_be.modules.interaction.service;

import java.util.List;

import com.vigo_be.infrastructure.sse.TripStreamLifecycle;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import com.vigo_be.modules.interaction.repository.VoteRequestRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InteractionCleanupServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b000000000000000000071");
    @Mock private CommentRepository comments;
    @Mock private VoteRepository votes;
    @Mock private VoteRequestRepository requests;
    @Mock private InteractionWriteSupport writes;
    @Mock private TripStreamLifecycle streams;
    @InjectMocks private InteractionCleanupService service;

    @Test
    void emptyItemPreviewReturnsZeroWithoutCounting() {
        var preview = service.previewForItems(TRIP_ID, List.of());

        assertEquals(0, preview.getVoteCount());
        assertEquals(0, preview.getCommentCount());
        verify(votes, never()).countByTripIdAndItemIdIn(TRIP_ID, List.of());
        verify(comments, never()).countByTripIdAndItemIdIn(TRIP_ID, List.of());
    }

    @Test
    void previewCountsBothVotesAndCommentsForItems() {
        List<ObjectId> itemIds = List.of(new ObjectId("64b000000000000000000072"));
        when(votes.countByTripIdAndItemIdIn(TRIP_ID, itemIds)).thenReturn(4L);
        when(comments.countByTripIdAndItemIdIn(TRIP_ID, itemIds)).thenReturn(7L);

        var preview = service.previewForItems(TRIP_ID, itemIds);

        assertEquals(4, preview.getVoteCount());
        assertEquals(7, preview.getCommentCount());
    }

    @Test
    void deletingTripRemovesInteractionsAndClosesTripStreamAfterCommit() {
        service.deleteForTrip(TRIP_ID);

        verify(votes).deleteByTripId(TRIP_ID);
        verify(comments).deleteByTripId(TRIP_ID);
        verify(requests).deleteByTripId(TRIP_ID);
        verify(streams).closeTripAfterCommit(TRIP_ID);
    }
}

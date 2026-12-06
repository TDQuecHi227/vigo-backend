package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.dto.request.CreateCommentRequest;
import com.vigo_be.modules.interaction.dto.request.UpdateCommentRequest;
import com.vigo_be.modules.interaction.dto.response.CommentResponse;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Comment;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.interaction.repository.CommentWriteRepository;
import com.vigo_be.modules.interaction.service.contract.InteractionItem;
import com.vigo_be.modules.interaction.service.contract.ItineraryAccess;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository comments;
    private final CommentWriteRepository commentWrites;
    private final TripMemberRepository members;
    private final UserRepository users;
    private final InteractionMapper mapper;
    private final TripEventPublisher events;

    // Chưa có implementation A thì API trả 503 rõ ràng, không làm hỏng startup
    // và không dùng bean giả để bỏ qua quyền/guard. Test B truyền mock qua Optional.of(...).
    private final Optional<ItineraryAccess> itineraryAccess;
    private final Optional<TripCollaborationGuard> collaborationGuard;

    public Page<CommentResponse> listComments(String tripId, String itemId, String actorUserId,
                                               int page, int size) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedItemId = InteractionValidation.parseId(itemId, "itemId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        Pageable pageable = commentPage(page, size);

        requireMember(parsedTripId, actorId);
        InteractionItem item = requireItineraryAccess().requireReadableItem(parsedTripId, parsedItemId, actorId);
        requireMatchingItem(item, parsedTripId, parsedItemId);

        Page<Comment> commentPage = comments.findByTripIdAndItemId(parsedTripId, parsedItemId, pageable);
        List<CommentResponse> responses = mapCommentPage(commentPage.getContent());
        return new PageImpl<>(responses, pageable, commentPage.getTotalElements());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public CommentResponse createComment(String tripId, String itemId, String actorUserId,
                                          CreateCommentRequest request) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedItemId = InteractionValidation.parseId(itemId, "itemId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        String content = normalizedContent(request.getContent());

        requireWritableMember(parsedTripId, actorId);
        acquireGuard(parsedTripId);
        TripMember currentMember = requireWritableMember(parsedTripId, actorId);
        requireWritableItem(parsedTripId, parsedItemId, actorId);

        User author = requireAuthor(currentMember.getUserId());
        Instant now = Instant.now();
        Comment comment = new Comment();
        comment.setId(new ObjectId());
        comment.setTripId(parsedTripId);
        comment.setItemId(parsedItemId);
        comment.setMemberId(currentMember.getId());
        comment.setContent(content);
        comment.setVersion(1L);
        comment.setCreatedAt(now);
        comment.setUpdatedAt(now);

        // Kiểm tra dữ liệu tác giả trước khi ghi. Chỉ insert bản ghi mới, không save đè.
        CommentResponse response = mapper.toCommentResponse(comment, currentMember, author);
        comments.insert(comment);
        publishCommentEvent(comment, TripEvent.EventType.COMMENT_CREATED, TripEvent.Action.CREATED, 1L, actorId);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public CommentResponse updateComment(String tripId, String commentId, String actorUserId,
                                          UpdateCommentRequest request) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedCommentId = InteractionValidation.parseId(commentId, "commentId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        InteractionValidation.requireExpectedVersion(request.getExpectedVersion());
        String content = normalizedContent(request.getContent());

        requireWritableMember(parsedTripId, actorId);
        acquireGuard(parsedTripId);
        TripMember currentMember = requireWritableMember(parsedTripId, actorId);
        Comment comment = requireComment(parsedTripId, parsedCommentId);
        requireWritableItem(parsedTripId, comment.getItemId(), actorId);

        // Organizer cũng không được sửa nội dung thay tác giả.
        requireOwnComment(comment, currentMember);
        InteractionValidation.requireMatchingVersion(comment.getVersion(), request.getExpectedVersion());
        User author = requireAuthor(currentMember.getUserId());
        mapper.toCommentResponse(comment, currentMember, author);

        Comment updated = commentWrites.updateContent(comment, request.getExpectedVersion(), content, Instant.now());
        if (updated == null) {
            throw InteractionException.versionConflict();
        }

        CommentResponse response = mapper.toCommentResponse(updated, currentMember, author);
        publishCommentEvent(updated, TripEvent.EventType.COMMENT_UPDATED, TripEvent.Action.UPDATED,
                updated.getVersion(), actorId);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void deleteComment(String tripId, String commentId, String actorUserId, Long expectedVersion) {
        ObjectId parsedTripId = InteractionValidation.parseId(tripId, "tripId");
        ObjectId parsedCommentId = InteractionValidation.parseId(commentId, "commentId");
        ObjectId actorId = InteractionValidation.parseId(actorUserId, "actorUserId");
        InteractionValidation.requireExpectedVersion(expectedVersion);

        requireWritableMember(parsedTripId, actorId);
        acquireGuard(parsedTripId);
        TripMember currentMember = requireWritableMember(parsedTripId, actorId);
        Comment comment = requireComment(parsedTripId, parsedCommentId);
        requireWritableItem(parsedTripId, comment.getItemId(), actorId);

        if (currentMember.getRole() != TripMember.TripRole.ORGANIZER) {
            requireOwnComment(comment, currentMember);
        }

        InteractionValidation.requireMatchingVersion(comment.getVersion(), expectedVersion);
        if (!commentWrites.delete(comment, expectedVersion)) {
            throw InteractionException.versionConflict();
        }

        // Version tombstone cao hơn bản cuối đã lưu; không cần giữ một document đã xóa.
        publishCommentEvent(comment, TripEvent.EventType.COMMENT_DELETED, TripEvent.Action.DELETED,
                comment.getVersion() + 1L, actorId);
    }

    private Pageable commentPage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw InteractionException.invalidInput("page phải từ 0; size phải từ 1 đến 100.");
        }

        Sort sort = Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id"));
        return PageRequest.of(page, size, sort);
    }

    private String normalizedContent(String content) {
        if (content == null) {
            throw InteractionException.invalidInput("Nội dung bình luận là bắt buộc.");
        }

        String normalized = content.strip();
        if (normalized.isBlank() || normalized.length() > 2000) {
            throw InteractionException.invalidInput("Bình luận phải có từ 1 đến 2.000 ký tự.");
        }

        return normalized;
    }

    private TripMember requireMember(ObjectId tripId, ObjectId userId) {
        TripMember membership = members.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(InteractionException::forbidden);

        if (membership.getId() == null || !tripId.equals(membership.getTripId())
                || !userId.equals(membership.getUserId()) || membership.getRole() == null) {
            throw InteractionException.dataNotReady();
        }

        return membership;
    }

    private TripMember requireWritableMember(ObjectId tripId, ObjectId userId) {
        TripMember membership = requireMember(tripId, userId);
        if (membership.getRole() != TripMember.TripRole.ORGANIZER
                && membership.getRole() != TripMember.TripRole.MEMBER) {
            throw InteractionException.forbidden();
        }

        return membership;
    }

    private Comment requireComment(ObjectId tripId, ObjectId commentId) {
        return comments.findByIdAndTripId(commentId, tripId).orElseThrow(InteractionException::commentNotFound);
    }

    private void requireOwnComment(Comment comment, TripMember currentMember) {
        if (!currentMember.getId().equals(comment.getMemberId())) {
            throw InteractionException.forbidden();
        }
    }

    private User requireAuthor(ObjectId authorUserId) {
        return users.findById(authorUserId).orElseThrow(InteractionException::dataNotReady);
    }

    private ItineraryAccess requireItineraryAccess() {
        return itineraryAccess.orElseThrow(InteractionException::integrationNotConfigured);
    }

    private void acquireGuard(ObjectId tripId) {
        // Kiểm tra đủ dependency trước khi guard thực hiện ghi vào Trip.
        requireItineraryAccess();
        TripCollaborationGuard guard = collaborationGuard.orElseThrow(InteractionException::integrationNotConfigured);
        guard.acquire(tripId);
    }

    private void requireWritableItem(ObjectId tripId, ObjectId itemId, ObjectId actorId) {
        InteractionItem item = requireItineraryAccess().requireWritableItem(tripId, itemId, actorId);
        requireMatchingItem(item, tripId, itemId);
    }

    private void requireMatchingItem(InteractionItem item, ObjectId tripId, ObjectId itemId) {
        if (item == null || !tripId.equals(item.getTripId()) || !itemId.equals(item.getItemId()) || item.getVersion() < 1) {
            throw InteractionException.dataNotReady();
        }
    }

    private List<CommentResponse> mapCommentPage(List<Comment> commentPage) {
        Set<ObjectId> authorMemberIds = new HashSet<>();
        for (Comment comment : commentPage) {
            if (comment.getMemberId() == null) {
                throw InteractionException.dataNotReady();
            }
            authorMemberIds.add(comment.getMemberId());
        }

        if (commentPage.isEmpty()) {
            return List.of();
        }

        Map<ObjectId, TripMember> authorMemberships = new HashMap<>();
        Set<ObjectId> authorUserIds = new HashSet<>();
        for (TripMember membership : members.findAllById(authorMemberIds)) {
            authorMemberships.put(membership.getId(), membership);
            if (membership.getUserId() != null) {
                authorUserIds.add(membership.getUserId());
            }
        }

        // Tải tác giả theo lô, tránh mỗi bình luận lại gọi DB một lần.
        Map<ObjectId, User> authors = new HashMap<>();
        for (User author : users.findAllById(authorUserIds)) {
            authors.put(author.getId(), author);
        }

        List<CommentResponse> responses = new ArrayList<>();
        for (Comment comment : commentPage) {
            TripMember authorMembership = authorMemberships.get(comment.getMemberId());
            if (authorMembership == null) {
                throw InteractionException.dataNotReady();
            }

            User author = authors.get(authorMembership.getUserId());
            responses.add(mapper.toCommentResponse(comment, authorMembership, author));
        }

        return responses;
    }

    private void publishCommentEvent(Comment comment, TripEvent.EventType type, TripEvent.Action action,
                                     long version, ObjectId actorId) {
        TripEvent event = new TripEvent(UUID.randomUUID().toString(), type, comment.getTripId().toHexString(),
                comment.getId().toHexString(), comment.getItemId().toHexString(), action, version, Instant.now(),
                List.of(), List.of(comment.getItemId().toHexString()), List.of(), null, actorId.toHexString());
        events.publishAfterCommit(event);
    }
}

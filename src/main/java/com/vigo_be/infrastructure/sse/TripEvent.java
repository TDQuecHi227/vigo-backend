package com.vigo_be.infrastructure.sse;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import lombok.Getter;

// Payload invalidation cố định; không nhận một Object tùy ý có thể chứa document/user riêng tư.
@Getter
public class TripEvent {

    private final String eventId;
    private final EventType type;
    private final String tripId;
    private final String entityId;
    private final String itemId;
    private final String actorUserId;
    private final Action action;
    private final long version;
    private final Instant occurredAt;
    private final List<String> affectedDayIds;
    private final List<String> affectedItemIds;
    private final List<String> removedItemIds;
    private final String nextVoteId;
    private final List<String> changedFields;

    public TripEvent(String eventId, EventType type, String tripId, String entityId,
            String itemId, Action action, long version, Instant occurredAt,
            List<String> affectedDayIds, List<String> affectedItemIds, List<String> removedItemIds) {
        this(eventId, type, tripId, entityId, itemId, action, version, occurredAt,
                affectedDayIds, affectedItemIds, removedItemIds, null);
    }

    public TripEvent(String eventId, EventType type, String tripId, String entityId,
                     String itemId, Action action, long version, Instant occurredAt,
                     List<String> affectedDayIds, List<String> affectedItemIds, List<String> removedItemIds,
                     String nextVoteId) {
        this(eventId, type, tripId, entityId, itemId, action, version, occurredAt,
                affectedDayIds, affectedItemIds, removedItemIds, nextVoteId, null);
    }

    public TripEvent(String eventId, EventType type, String tripId, String entityId,
                     String itemId, Action action, long version, Instant occurredAt,
                     List<String> affectedDayIds, List<String> affectedItemIds, List<String> removedItemIds,
                     String nextVoteId, String actorUserId) {
        this(eventId, type, tripId, entityId, itemId, action, version, occurredAt,
                affectedDayIds, affectedItemIds, removedItemIds, nextVoteId, actorUserId, List.of());
    }

    public TripEvent(String eventId, EventType type, String tripId, String entityId,
                     String itemId, Action action, long version, Instant occurredAt,
                     List<String> affectedDayIds, List<String> affectedItemIds, List<String> removedItemIds,
                     String nextVoteId, String actorUserId, List<String> changedFields) {
        this.nextVoteId = nextVoteId;
        this.actorUserId = actorUserId;
        this.eventId = Objects.requireNonNull(eventId, "eventId is required");
        this.type = Objects.requireNonNull(type, "type is required");
        this.tripId = Objects.requireNonNull(tripId, "tripId is required");
        this.entityId = entityId;
        this.itemId = itemId;
        this.action = Objects.requireNonNull(action, "action is required");

        if (version < 1) {
            throw new IllegalArgumentException("Event version must be positive");
        }

        this.version = version;
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt is required");
        // Snapshot trước khi đăng ký gửi sau commit, tránh caller sửa danh sách trong
        // lúc chờ.
        this.affectedDayIds = copyIds(affectedDayIds);
        this.affectedItemIds = copyIds(affectedItemIds);
        this.removedItemIds = copyIds(removedItemIds);
        this.changedFields = copyIds(changedFields);
    }

    private List<String> copyIds(List<String> ids) {
        if (ids == null) {
            return List.of();
        }

        return List.copyOf(ids);
    }

    public enum EventType {
        TRIP_UPDATED,
        ITINERARY_UPDATED,
        VOTE_UPDATED,
        COMMENT_CREATED,
        COMMENT_UPDATED,
        COMMENT_DELETED,
        MEMBERSHIP_UPDATED,
        FINANCE_UPDATED
    }

    public enum Action {
        ITEM_CREATED,
        ITEM_UPDATED,
        ITEMS_REORDERED,
        ITEM_DELETED,
        DATES_CHANGED,
        PLACE_CONFIRMED,
        OPTION_ADDED,
        BALLOT_CHANGED,
        BALLOT_WITHDRAWN,
        DEADLINE_CHANGED,
        CLOSED,
        REOPENED,
        RUNOFF_CREATED,
        CONFIRMED,
        CANCELLED,
        RESULTS_RECALCULATED,
        CREATED,
        UPDATED,
        DELETED,
        ROLE_CHANGED,
        MEMBER_REMOVED,
        MEMBER_LEFT,
        MEMBER_JOINED,
        EXPENSE_CREATED,
        EXPENSE_UPDATED,
        EXPENSE_DELETED,
        SETTLEMENT_CREATED,
        SETTLEMENT_CONFIRMED,
        SETTLEMENT_REJECTED,
        SETTLEMENT_CANCELED
    }
}

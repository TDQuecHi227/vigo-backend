package com.vigo_be.modules.finance.service;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@RequiredArgsConstructor
public class FinanceAccessHelper {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final TripCollaborationGuard collaborationGuard;
    private final TripEventPublisher eventPublisher;

    public ObjectId parseObjectId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ");
        }
        return new ObjectId(value);
    }

    public TripMember requireTripMember(ObjectId tripId, ObjectId userId) {
        return tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Bạn không phải thành viên của chuyến đi này"));
    }

    public TripMember requireWriteMember(ObjectId tripId, ObjectId userId) {
        TripMember member = requireTripMember(tripId, userId);
        if (member.getRole() == TripRole.VIEWER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Người xem không có quyền thực hiện thao tác tài chính");
        }
        return member;
    }

    public Trip requireTrip(ObjectId tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi"));
    }

    public Map<ObjectId, TripMember> loadTripMembersMap(ObjectId tripId) {
        Map<ObjectId, TripMember> map = new HashMap<>();
        for (TripMember m : tripMemberRepository.findByTripId(tripId)) {
            map.put(m.getUserId(), m);
        }
        return map;
    }

    public Map<ObjectId, User> loadUsersMap(Collection<ObjectId> userIds) {
        Map<ObjectId, User> map = new HashMap<>();
        for (User u : userRepository.findAllById(userIds)) {
            map.put(u.getId(), u);
        }
        return map;
    }

    public String displayName(Map<ObjectId, User> users, ObjectId id) {
        if (id == null) {
            return null;
        }
        User u = users.get(id);
        if (u == null) {
            return "Thành viên đã rời";
        }
        if (u.getDisplayName() != null && !u.getDisplayName().isBlank()) {
            return u.getDisplayName();
        }
        return u.getEmail() != null ? u.getEmail() : "Thành viên";
    }

    /** Khóa ghi theo trip trong transaction hiện tại trước khi đọc/ghi dữ liệu tài chính. */
    public void acquireWriteGuard(ObjectId tripId) {
        collaborationGuard.acquire(tripId);
    }

    /** Phải gọi trong transaction ghi: tranh quyền ghi theo trip rồi phát SSE sau commit. */
    public void publishFinanceEvent(ObjectId tripId, ObjectId entityId, ObjectId actorUserId, TripEvent.Action action) {
        collaborationGuard.acquire(tripId);
        long version = 1L;
        Trip trip = tripRepository.findById(tripId).orElse(null);
        if (trip != null && trip.getCollaborationVersion() != null) {
            version = Math.max(1L, trip.getCollaborationVersion());
        }
        TripEvent event = new TripEvent(UUID.randomUUID().toString(), TripEvent.EventType.FINANCE_UPDATED,
                tripId.toHexString(), entityId != null ? entityId.toHexString() : null, null, action, version,
                Instant.now(), List.of(), List.of(), List.of(), null,
                actorUserId != null ? actorUserId.toHexString() : null);
        eventPublisher.publishAfterCommit(event);
    }
}

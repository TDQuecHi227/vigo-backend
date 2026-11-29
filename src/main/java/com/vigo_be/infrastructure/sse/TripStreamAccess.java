package com.vigo_be.infrastructure.sse;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TripStreamAccess {

    private final AuthService auth;
    private final TripMemberRepository members;
    private final TripRepository trips;

    public String bearerToken(String header) {
        if (header == null || header.length() > 4096 || !header.regionMatches(true, 0, "Bearer ", 0, 7)
                || header.length() == 7) {
            throw new TripStreamException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Cần Bearer JWT để mở SSE.");
        }
        return header.substring(7);
    }

    public TripStreamIdentity authorize(ObjectId tripId, String token) {
        try {
            // Dùng lại logic auth thật: JWT hết hạn, logout, khóa user và đổi mật khẩu đều bị từ chối.
            AuthPrincipal principal = auth.authenticate(token);
            ObjectId userId = principal.user().getId();
            TripMember membership = members.findByTripIdAndUserId(tripId, userId)
                    .orElseThrow(() -> new TripStreamException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không còn là thành viên chuyến đi."));
            if (membership.getId() == null || membership.getRole() == null
                    || !tripId.equals(membership.getTripId()) || !userId.equals(membership.getUserId())) {
                throw new TripStreamException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Membership không hợp lệ.");
            }
            if (!trips.existsById(tripId)) {
                throw new TripStreamException(HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND", "Chuyến đi không còn tồn tại.");
            }
            return new TripStreamIdentity(userId, principal.sessionId(), membership.getId());
        } catch (AuthException exception) {
            throw new TripStreamException(exception.getStatus(), exception.getCode(), exception.getMessage());
        } catch (DataAccessException exception) {
            throw new TripStreamException(HttpStatus.SERVICE_UNAVAILABLE, "STREAM_UNAVAILABLE", "Tạm thời không thể kiểm tra quyền SSE.");
        }
    }
}

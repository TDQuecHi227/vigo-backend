package com.vigo_be.modules.user.service;

import com.vigo_be.modules.audit.service.ActivityLogService;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.user.dto.AdminUserResponse;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.model.User.UserStatus;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AdminUserService {
    private final UserRepository users;
    private final AuthService auth;
    private final ActivityLogService activityLogs;

    public Page<AdminUserResponse> list(UserStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải từ 0; size phải từ 1 đến 50.");
        }
        Pageable pageable = PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt", "_id"));
        Page<User> result = status == null ? users.findAll(pageable) : users.findByStatus(status, pageable);
        return new PageImpl<>(result.getContent().stream().map(this::toResponse).toList(),
                pageable, result.getTotalElements());
    }

    public AdminUserResponse changeStatus(String adminId, String targetUserId, UserStatus newStatus) {
        ObjectId actorId = parseId(adminId, "adminId");
        ObjectId targetId = parseId(targetUserId, "userId");
        if (actorId.equals(targetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Admin không thể tự khóa tài khoản của mình.");
        }
        if (newStatus == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status là bắt buộc.");
        }

        User user = users.findById(targetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy tài khoản."));
        if (user.getSystemRole() == User.SystemRole.ADMIN && newStatus == UserStatus.LOCKED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Không thể khóa tài khoản admin bằng API quản lý cơ bản.");
        }
        if (user.getStatus() == newStatus) {
            return toResponse(user);
        }

        user.setStatus(newStatus);
        User saved = users.save(user);
        auth.logoutAll(targetId);
        activityLogs.record(actorId, null, "USER_STATUS_CHANGED", "USER", targetId,
                "Admin đã cập nhật trạng thái tài khoản thành " + newStatus + ".");
        return toResponse(saved);
    }

    private AdminUserResponse toResponse(User user) {
        return new AdminUserResponse(
                user.getId().toHexString(), user.getDisplayName(), user.getEmail(),
                user.getAuthProvider(), user.getStatus(), user.getSystemRole(), user.getCreatedAt());
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }
}

package com.vigo_be.modules.user.controller;

import com.vigo_be.modules.user.dto.AdminUserResponse;
import com.vigo_be.modules.user.model.User.UserStatus;
import com.vigo_be.modules.user.service.AdminUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/users")
@RequiredArgsConstructor
public class AdminUserController {
    private final AdminUserService users;

    @GetMapping
    public PagedModel<AdminUserResponse> list(
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<AdminUserResponse> result = users.list(status, page, size);
        return new PagedModel<>(result);
    }

    @PatchMapping("/{userId}/status")
    public AdminUserResponse updateStatus(
            @PathVariable String userId,
            Authentication authentication,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return users.changeStatus(authentication.getName(), userId, request.status());
    }

    public record UpdateUserStatusRequest(@NotNull UserStatus status) { }
}

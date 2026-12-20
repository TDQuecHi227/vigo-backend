package com.vigo_be.modules.user.service;

import com.vigo_be.modules.audit.service.ActivityLogService;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.model.User.UserStatus;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {
    private static final ObjectId ADMIN_ID = new ObjectId("64b000000000000000000001");
    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000002");

    @Mock
    private UserRepository users;

    @Mock
    private AuthService auth;

    @Mock
    private ActivityLogService activityLogs;

    @InjectMocks
    private AdminUserService adminUserService;

    @Test
    void lockingUserRevokesTheirSessionsAndWritesActivity() {
        User user = new User();
        user.setId(USER_ID);
        user.setDisplayName("Test User");
        user.setEmail("test@example.test");
        user.setStatus(UserStatus.ACTIVE);
        user.setSystemRole(User.SystemRole.USER);
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
        when(users.save(user)).thenReturn(user);

        var response = adminUserService.changeStatus(ADMIN_ID.toHexString(), USER_ID.toHexString(), UserStatus.LOCKED);

        assertEquals(UserStatus.LOCKED, response.status());
        verify(auth).logoutAll(USER_ID);
        verify(activityLogs).record(ADMIN_ID, null, "USER_STATUS_CHANGED", "USER", USER_ID,
                "Admin đã cập nhật trạng thái tài khoản thành LOCKED.");
    }

    @Test
    void adminCannotLockTheirOwnAccount() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> adminUserService.changeStatus(ADMIN_ID.toHexString(), ADMIN_ID.toHexString(), UserStatus.LOCKED));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(users, never()).findById(ADMIN_ID);
    }
}

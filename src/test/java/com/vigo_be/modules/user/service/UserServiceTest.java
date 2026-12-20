package com.vigo_be.modules.user.service;

import com.vigo_be.modules.user.dto.UpdateUserProfileRequest;
import com.vigo_be.modules.user.model.User;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final ObjectId USER_ID = new ObjectId("64b000000000000000000011");

    @Mock
    private UserRepository users;

    @InjectMocks
    private UserService service;

    @Test
    void readsExistingProfile() {
        User user = user("  Vũ An  ");
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));

        var response = service.getProfile(USER_ID);

        assertEquals("  Vũ An  ", response.displayName());
        assertEquals("user@example.test", response.email());
    }

    @Test
    void updatesAndTrimsDisplayNameBeforeSaving() {
        User user = user("Old Name");
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
        when(users.save(user)).thenReturn(user);
        UpdateUserProfileRequest request = new UpdateUserProfileRequest("  New Name  ");

        var response = service.updateProfile(USER_ID, request);

        assertEquals("New Name", user.getDisplayName());
        assertEquals("New Name", response.displayName());
        verify(users).save(user);
    }

    @Test
    void returnsNotFoundWhenProfileDoesNotExist() {
        when(users.findById(USER_ID)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getProfile(USER_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    private User user(String displayName) {
        User user = new User();
        user.setId(USER_ID);
        user.setEmail("user@example.test");
        user.setDisplayName(displayName);
        return user;
    }
}

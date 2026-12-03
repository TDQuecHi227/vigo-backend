package com.vigo_be.modules.user.service;

import com.vigo_be.modules.user.dto.UpdateUserProfileRequest;
import com.vigo_be.modules.user.dto.UserProfileResponse;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    public UserProfileResponse getProfile(ObjectId userId) {
        User user = findUser(userId);
        return UserProfileResponse.from(user);
    }

    public UserProfileResponse updateProfile(ObjectId userId, UpdateUserProfileRequest request) {
        User user = findUser(userId);
        user.setDisplayName(request.displayName().trim());
        User saved = userRepository.save(user);
        return UserProfileResponse.from(saved);
    }

    private User findUser(ObjectId userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy người dùng"
                ));
    }
}

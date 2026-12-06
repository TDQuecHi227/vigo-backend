package com.vigo_be.modules.user.repository;

import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.model.User.UserStatus;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface UserRepository extends MongoRepository<User, ObjectId> {
    Optional<User> findByGoogleIssuerAndGoogleSubject(String issuer, String subject);
    Optional<User> findByEmail(String email);
    Page<User> findByStatus(UserStatus status, Pageable pageable);
}

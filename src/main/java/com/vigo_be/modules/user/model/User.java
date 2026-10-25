package com.vigo_be.modules.user.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "users")
public class User {

    @Id
    private ObjectId id;

    private String displayName;

    @Indexed(unique = true)
    private String email;

    private String passwordHash;
    private AuthProvider authProvider;
    private UserStatus status;
    private SystemRole systemRole;
    private Instant createdAt;
    private Instant updatedAt;

    public enum AuthProvider {
        LOCAL,
        GOOGLE
    }

    public enum UserStatus {
        ACTIVE,
        LOCKED
    }

    public enum SystemRole {
        USER,
        ADMIN
    }
}

package com.vigo_be.modules.user.model;

import java.time.Instant;

import lombok.Getter;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "users")
@CompoundIndex(name = "google_identity_unique", def = "{'googleIssuer': 1, 'googleSubject': 1}",
        unique = true, partialFilter = "{'googleIssuer': {'$type': 'string'}, 'googleSubject': {'$type': 'string'}}")
public class User {

    @Id
    private ObjectId id;

    private String displayName;

    @Indexed(unique = true)
    private String email;

    @Field(write = Field.Write.ALWAYS)
    private String passwordHash;
    private Instant emailVerifiedAt;
    // Tăng khi đổi mật khẩu để vô hiệu hóa cả phiên được tạo đồng thời.
    private long credentialsVersion;
    private EmailToken emailVerification;
    private int emailVerificationAttempts;
    private EmailToken passwordReset;
    private AuthProvider authProvider;
    private String googleIssuer;
    private String googleSubject;
    private UserStatus status;
    private SystemRole systemRole;
    @CreatedDate
    private Instant createdAt;
    @LastModifiedDate
    private Instant updatedAt;

    public enum AuthProvider {
        LOCAL,
        GOOGLE
    }

    public record EmailToken(String hash, Instant expiresAt, Instant sentAt) { }

    public enum UserStatus {
        PENDING_VERIFICATION,
        ACTIVE,
        LOCKED
    }

    public enum SystemRole {
        USER,
        ADMIN
    }
}

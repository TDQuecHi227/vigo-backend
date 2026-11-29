package com.vigo_be.modules.auth.model;

import java.time.Instant;

import lombok.Getter;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "auth_sessions")
public class AuthSession {

    @Id
    private ObjectId id;

    @Indexed
    private ObjectId userId;
    private String refreshTokenHash;
    private long credentialsVersion;
    private String deviceName;
    private Instant lastUsedAt;
    // Null cho đăng nhập duy trì đến khi thu hồi, theo chính sách auth hiện tại.
    private Instant expiresAt;
    private Instant revokedAt;
    private Instant createdAt;
}

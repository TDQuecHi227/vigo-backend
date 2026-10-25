package com.vigo_be.modules.auth.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "auth_sessions")
public class AuthSession {

    @Id
    private ObjectId id;

    private ObjectId userId;
    private String refreshTokenHash;
    private Instant expiresAt;
    private Instant revokedAt;
    private Instant createdAt;
}

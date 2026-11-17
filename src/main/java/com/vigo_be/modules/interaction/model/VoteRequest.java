package com.vigo_be.modules.interaction.model;

import java.time.Instant;

import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.dto.response.ConfirmedItemResponse;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Chỉ lưu kết quả công khai của request, không lưu JWT hoặc key gốc. */
@Getter
@Setter
@NoArgsConstructor
@Document(collection = "interaction_requests")
public class VoteRequest {

    // SHA-256 của actor + method/route cụ thể + key; _id đã có unique index của MongoDB.
    @Id
    private String id;
    private ObjectId actorUserId;
    private ObjectId tripId;
    private ObjectId itemId;
    private String payloadHash;
    private VoteResponse response;
    private ConfirmedItemResponse confirmedItem;
    private int statusCode;
    private Instant createdAt;

    @Indexed(name = "interaction_request_expiry", expireAfter = "0s")
    private Instant expiresAt;
}

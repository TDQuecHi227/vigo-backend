package com.vigo_be.modules.interaction.repository;

import java.time.Instant;

import com.vigo_be.modules.interaction.model.VoteRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class VoteRequestWriteRepository {

    private final MongoTemplate mongo;

    public void saveResult(VoteRequest request, Instant now) {
        // Chỉ claim key chưa có hoặc đã hết hạn. Key còn hiệu lực không được ghi đè.
        // Nếu key còn hiệu lực tồn tại, upsert gặp duplicate _id và toàn bộ transaction rollback.
        Query query = Query.query(Criteria.where("_id").is(request.getId()).and("expiresAt").lte(now));
        Update update = new Update()
                .set("actorUserId", request.getActorUserId())
                .set("tripId", request.getTripId())
                .set("itemId", request.getItemId())
                .set("payloadHash", request.getPayloadHash())
                .set("response", request.getResponse())
                .set("confirmedItem", request.getConfirmedItem())
                .set("statusCode", request.getStatusCode())
                .set("createdAt", request.getCreatedAt())
                .set("expiresAt", request.getExpiresAt());
        mongo.upsert(query, update, VoteRequest.class);
    }
}

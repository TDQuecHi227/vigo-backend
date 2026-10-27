package com.vigo_be.modules.auth.repository;

import com.vigo_be.modules.auth.model.AuthSession;
import org.bson.types.ObjectId;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class AuthSessionRepository {
    private final MongoTemplate mongo;

    public AuthSession insert(AuthSession session) {
        return mongo.insert(session);
    }

    public AuthSession findActive(String id) {
        if (!ObjectId.isValid(id)) { return null; }
        return mongo.findOne(Query.query(Criteria.where("_id").is(new ObjectId(id)).and("revokedAt").is(null)), AuthSession.class);
    }

    public AuthSession rotate(String id, String oldHash, String newHash) {
        if (!ObjectId.isValid(id)) { return null; }
        // Chỉ request còn giữ hash hiện tại được đổi token. Không dùng read -> save.
        Query query = Query.query(Criteria.where("_id").is(new ObjectId(id))
                .and("refreshTokenHash").is(oldHash).and("revokedAt").is(null));
        return mongo.findAndModify(query, new Update().set("refreshTokenHash", newHash)
                        .set("lastUsedAt", Instant.now()), FindAndModifyOptions.options().returnNew(true), AuthSession.class);
    }

    public List<AuthSession> listActive(ObjectId userId, int page) {
        return mongo.find(Query.query(Criteria.where("userId").is(userId).and("revokedAt").is(null))
                .with(Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("_id")))
                .skip((long) page * 20).limit(20), AuthSession.class);
    }

    public boolean revoke(ObjectId userId, String sessionId) {
        if (!ObjectId.isValid(sessionId)) { return false; }
        return mongo.updateFirst(Query.query(Criteria.where("_id").is(new ObjectId(sessionId)).and("userId").is(userId)
                        .and("revokedAt").is(null)), revoked(), AuthSession.class).getModifiedCount() > 0;
    }

    public void revokeAll(ObjectId userId) {
        mongo.updateMulti(Query.query(Criteria.where("userId").is(userId).and("revokedAt").is(null)),
                revoked(), AuthSession.class);
    }

    private Update revoked() {
        return new Update().set("revokedAt", Instant.now()).unset("refreshTokenHash");
    }
}

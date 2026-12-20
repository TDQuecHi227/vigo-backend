package com.vigo_be.modules.auth.repository;

import com.vigo_be.modules.user.model.User;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;

/** Các điều kiện bảo mật và cập nhật phải chạy trong cùng một lần ghi document user. */
@Repository
@RequiredArgsConstructor
public class AccountSecurityRepository {
    public static final int MAX_VERIFICATION_ATTEMPTS = 5;

    public enum Purpose {
        VERIFY_EMAIL("emailVerification"), RESET_PASSWORD("passwordReset");
        private final String field;
        Purpose(String field) { this.field = field; }
    }

    private final MongoTemplate mongo;

    public boolean issue(User user, Purpose purpose, User.EmailToken token, Instant cooldownBefore) {
        Criteria criteria = Criteria.where("_id").is(user.getId())
                .and("authProvider").is(User.AuthProvider.LOCAL)
                .and("passwordHash").is(user.getPasswordHash())
                .orOperator(Criteria.where(purpose.field + ".sentAt").is(null),
                        Criteria.where(purpose.field + ".sentAt").lte(cooldownBefore));
        if (purpose == Purpose.VERIFY_EMAIL) {
            criteria.and("status").in(User.UserStatus.PENDING_VERIFICATION, User.UserStatus.ACTIVE)
                    .and("emailVerifiedAt").is(null);
        } else {
            criteria.and("status").is(User.UserStatus.ACTIVE);
        }
        Update update = new Update().set(purpose.field, token);
        if (purpose == Purpose.VERIFY_EMAIL) {
            update.set("emailVerificationAttempts", 0);
        }
        return mongo.updateFirst(Query.query(criteria), update, User.class)
                .getModifiedCount() > 0;
    }

    public void clearFailedDelivery(ObjectId id, Purpose purpose, String hash) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and(purpose.field + ".hash").is(hash)),
                new Update().unset(purpose.field), User.class);
    }

    public User verifyEmail(ObjectId id, String hash, Instant now) {
        Criteria criteria = Criteria.where("_id").is(id)
                .and("authProvider").is(User.AuthProvider.LOCAL)
                .and("status").in(User.UserStatus.PENDING_VERIFICATION, User.UserStatus.ACTIVE)
                .and("emailVerifiedAt").is(null)
                .and("emailVerification.hash").is(hash)
                .and("emailVerification.expiresAt").gt(now)
                .and("emailVerificationAttempts").lt(MAX_VERIFICATION_ATTEMPTS);
        return modify(criteria, new Update().set("emailVerifiedAt", now)
                .set("status", User.UserStatus.ACTIVE).set("updatedAt", now)
                .set("emailVerificationAttempts", 0).unset("emailVerification"));
    }

    public boolean recordInvalidVerificationAttempt(ObjectId id, String hash) {
        Criteria criteria = Criteria.where("_id").is(id)
                .and("authProvider").is(User.AuthProvider.LOCAL)
                .and("status").in(User.UserStatus.PENDING_VERIFICATION, User.UserStatus.ACTIVE)
                .and("emailVerifiedAt").is(null)
                .and("emailVerification.hash").is(hash)
                .and("emailVerificationAttempts").lt(MAX_VERIFICATION_ATTEMPTS);
        return mongo.updateFirst(Query.query(criteria), new Update().inc("emailVerificationAttempts", 1), User.class)
                .getModifiedCount() > 0;
    }

    public User resetPassword(User user, String hash, String newPasswordHash, Instant now) {
        return modify(validToken(user.getId(), Purpose.RESET_PASSWORD, hash, now)
                .and("passwordHash").is(user.getPasswordHash()), passwordUpdate(newPasswordHash, now));
    }

    public User changePassword(User user, String newPasswordHash, Instant now) {
        return modify(local(user.getId()).and("passwordHash").is(user.getPasswordHash()), passwordUpdate(newPasswordHash, now));
    }

    private Criteria local(ObjectId id) {
        return Criteria.where("_id").is(id).and("authProvider").is(User.AuthProvider.LOCAL)
                .and("status").is(User.UserStatus.ACTIVE);
    }

    private Criteria validToken(ObjectId id, Purpose purpose, String hash, Instant now) {
        return local(id).and(purpose.field + ".hash").is(hash).and(purpose.field + ".expiresAt").gt(now);
    }

    private Update passwordUpdate(String hash, Instant now) {
        return new Update().set("passwordHash", hash).set("updatedAt", now).inc("credentialsVersion", 1)
                .unset("passwordReset");
    }

    private User modify(Criteria criteria, Update update) {
        return mongo.findAndModify(Query.query(criteria), update,
                FindAndModifyOptions.options().returnNew(true), User.class);
    }
}

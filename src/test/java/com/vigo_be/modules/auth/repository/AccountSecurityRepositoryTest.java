package com.vigo_be.modules.auth.repository;

import java.time.Instant;

import com.mongodb.client.result.UpdateResult;
import com.vigo_be.modules.user.model.User;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountSecurityRepositoryTest {

    private static final ObjectId USER_ID = new ObjectId("64b0000000000000000000a1");

    @Mock private MongoTemplate mongo;
    @InjectMocks private AccountSecurityRepository repository;

    @Test
    void issuesVerificationTokenAndReportsWhenCooldownBlocksWrite() {
        User user = user();
        User.EmailToken token = new User.EmailToken("hash", Instant.now().plusSeconds(300), Instant.now());
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(User.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null), UpdateResult.acknowledged(1L, 0L, null));

        assertTrue(repository.issue(user, AccountSecurityRepository.Purpose.VERIFY_EMAIL, token, Instant.now()));
        assertFalse(repository.issue(user, AccountSecurityRepository.Purpose.RESET_PASSWORD, token, Instant.now()));
    }

    @Test
    void recordsInvalidAttemptsAndClearsFailedDeliveryToken() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(User.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        assertTrue(repository.recordInvalidVerificationAttempt(USER_ID, "wrong-hash"));
        repository.clearFailedDelivery(USER_ID, AccountSecurityRepository.Purpose.VERIFY_EMAIL, "token-hash");

        verify(mongo, org.mockito.Mockito.times(2)).updateFirst(any(Query.class), any(Update.class), eq(User.class));
    }

    @Test
    void returnsModifiedUserForVerificationAndPasswordUpdates() {
        User user = user();
        when(mongo.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(User.class)))
                .thenReturn(user, user, user);
        Instant now = Instant.now();

        assertSame(user, repository.verifyEmail(USER_ID, "verify-hash", now));
        assertSame(user, repository.resetPassword(user, "reset-hash", "new-hash", now));
        assertSame(user, repository.changePassword(user, "next-hash", now));
    }

    private User user() {
        User user = new User();
        user.setId(USER_ID);
        user.setPasswordHash("old-hash");
        return user;
    }
}

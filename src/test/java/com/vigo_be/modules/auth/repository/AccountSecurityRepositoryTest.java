package com.vigo_be.modules.auth.repository;

import com.vigo_be.modules.auth.repository.AccountSecurityRepository.Purpose;
import com.vigo_be.modules.user.model.User;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;

import java.time.Instant;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountSecurityRepositoryTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final AccountSecurityRepository repository = new AccountSecurityRepository(mongo);
    private final User user = User.builder().id(new ObjectId()).passwordHash("current-hash").build();
    private final Instant now = Instant.now();

    @Test
    void resetAtomicallyChecksOwnerPurposeExpiryAndCurrentPasswordWhileInvalidatingSessions() {
        repository.resetPassword(user, "reset-hash", "new-password-hash", now);
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).findAndModify(query.capture(), update.capture(), any(FindAndModifyOptions.class), eq(User.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("_id", user.getId())
                .containsEntry("authProvider", User.AuthProvider.LOCAL).containsEntry("status", User.UserStatus.ACTIVE)
                .containsEntry("passwordReset.hash", "reset-hash").containsEntry("passwordReset.expiresAt", new Document("$gt", now))
                .containsEntry("passwordHash", "current-hash");
        assertThat(update.getValue().getUpdateObject().get("$set", Document.class)).containsEntry("passwordHash", "new-password-hash");
        assertThat(update.getValue().getUpdateObject().get("$inc", Document.class)).containsEntry("credentialsVersion", 1);
        assertThat(update.getValue().getUpdateObject().get("$unset", Document.class)).containsKey("passwordReset");
    }

    @Test
    void verificationConsumesOnlyMatchingUnexpiredVerificationToken() {
        repository.verifyEmail(user.getId(), "verify-hash", now);
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).findAndModify(query.capture(), update.capture(), any(FindAndModifyOptions.class), eq(User.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("emailVerifiedAt", null)
                .containsEntry("emailVerification.hash", "verify-hash")
                .containsEntry("emailVerification.expiresAt", new Document("$gt", now));
        assertThat(update.getValue().getUpdateObject().get("$set", Document.class)).containsEntry("emailVerifiedAt", now);
        assertThat(update.getValue().getUpdateObject().get("$unset", Document.class)).containsKey("emailVerification");
    }

    @Test
    void sendingUsesAtomicCooldownAndCannotOverwriteAConcurrentPasswordChange() {
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(User.class)))
                .thenReturn(com.mongodb.client.result.UpdateResult.acknowledged(1, 1L, null));
        assertThat(repository.issue(user, Purpose.RESET_PASSWORD,
                new User.EmailToken("hash", now.plusSeconds(900), now), now.minusSeconds(60))).isTrue();
        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).updateFirst(query.capture(), any(UpdateDefinition.class), eq(User.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("passwordHash", "current-hash")
                .containsEntry("authProvider", User.AuthProvider.LOCAL).containsKey("$or");
        assertThat(query.getValue().getQueryObject().get("$or", java.util.List.class))
                .contains(new Document("passwordReset.sentAt", new Document("$lte", now.minusSeconds(60))));
    }

    @Test
    void changeRequiresLocalOwnerAndCompareAndSetOnPasswordWithoutVerificationGate() {
        repository.changePassword(user, "new-hash", now);
        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findAndModify(query.capture(), any(UpdateDefinition.class), any(FindAndModifyOptions.class), eq(User.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("_id", user.getId())
                .containsEntry("passwordHash", "current-hash").doesNotContainKey("emailVerifiedAt");
    }
}

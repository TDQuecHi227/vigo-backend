package com.vigo_be.modules.auth.repository;

import org.bson.types.ObjectId;

import com.vigo_be.modules.auth.model.AuthSession;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthSessionRepositoryTest {
    @Test
    void refreshRotationRequiresTheCurrentHashAndAnUnrevokedLoginInOneWrite() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        AuthSessionRepository repository = new AuthSessionRepository(mongo);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<UpdateDefinition> update = ArgumentCaptor.forClass(UpdateDefinition.class);
        ArgumentCaptor<FindAndModifyOptions> options = ArgumentCaptor.forClass(FindAndModifyOptions.class);
        repository.rotate("020000000000000000000001", "old-hash", "new-hash");
        verify(mongo).findAndModify(query.capture(), update.capture(), options.capture(), eq(AuthSession.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("_id", new ObjectId("020000000000000000000001"))
                .containsEntry("refreshTokenHash", "old-hash").containsEntry("revokedAt", null);
        assertThat(update.getValue().getUpdateObject().get("$set", org.bson.Document.class))
                .containsEntry("refreshTokenHash", "new-hash");
        assertThat(options.getValue().isReturnNew()).isTrue();
    }

    @Test
    void deletingADeviceMustAlsoMatchItsOwner() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(AuthSession.class)))
                .thenReturn(com.mongodb.client.result.UpdateResult.acknowledged(0, 0L, null));
        AuthSessionRepository repository = new AuthSessionRepository(mongo);
        assertThat(repository.revoke(new ObjectId("010000000000000000000001"), "020000000000000000000002")).isFalse();
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).updateFirst(query.capture(), any(UpdateDefinition.class), eq(AuthSession.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("userId", new ObjectId("010000000000000000000001"))
                .containsEntry("_id", new ObjectId("020000000000000000000002"));
    }
}

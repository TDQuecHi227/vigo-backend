package com.vigo_be.modules.user.model;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

import java.util.Set;
import java.time.Instant;

import static org.assertj.core.api.Assertions.*;

class UserMappingTest {
    @Test
    void emailTokensRoundTripAndLegacyCredentialsDefaultToZero() throws Exception {
        MongoMappingContext context = mappingContext();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.afterPropertiesSet();
        Instant now = Instant.parse("2026-10-30T00:00:00Z");
        User user = User.builder().id(new ObjectId()).emailVerifiedAt(now).credentialsVersion(2)
                .emailVerification(new User.EmailToken("verify-hash", now.plusSeconds(86400), now))
                .passwordReset(new User.EmailToken("reset-hash", now.plusSeconds(900), now)).build();
        Document document = new Document();
        converter.write(user, document);
        assertThat(document.get("passwordReset", Document.class)).containsEntry("hash", "reset-hash")
                .containsEntry("expiresAt", java.util.Date.from(now.plusSeconds(900)));
        User restored = converter.read(User.class, document);
        assertThat(restored.getPasswordReset()).isEqualTo(user.getPasswordReset());
        assertThat(restored.getEmailVerification()).isEqualTo(user.getEmailVerification());
        assertThat(restored.getCredentialsVersion()).isEqualTo(2);
        assertThat(converter.read(User.class, new Document("_id", new ObjectId())).getCredentialsVersion()).isZero();
    }

    @Test
    void googleUserUsesObjectIdAndTheRequestedMongoFieldNames() throws Exception {
        MongoMappingContext context = mappingContext();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.afterPropertiesSet();
        User user = User.builder().id(new ObjectId("010000000000000000000002")).displayName("An").email("an@example.test")
                .authProvider(User.AuthProvider.GOOGLE).status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
        Document document = new Document();
        converter.write(user, document);
        assertThat(document.get("_id")).isEqualTo(user.getId());
        assertThat(document).containsEntry("displayName", "An").containsEntry("passwordHash", null)
                .containsEntry("authProvider", "GOOGLE").containsEntry("status", "ACTIVE").containsEntry("systemRole", "USER")
                .doesNotContainKeys("name", "roles", "enabled");
    }

    @Test
    void googleIdentityUniqueIndexExcludesLocalUsersWithoutGoogleFields() throws Exception {
        var indexes = new MongoPersistentEntityIndexResolver(mappingContext()).resolveIndexFor(User.class);
        boolean found = false;
        for (var index : indexes) {
            if (index.getIndexKeys().containsKey("googleSubject")) {
                assertThat(index.getIndexOptions()).containsEntry("unique", true)
                        .containsEntry("partialFilterExpression", Document.parse(
                                "{'googleIssuer': {'$type': 'string'}, 'googleSubject': {'$type': 'string'}}"));
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    private MongoMappingContext mappingContext() throws Exception {
        MongoMappingContext context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> { }).getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(User.class));
        context.afterPropertiesSet();
        return context;
    }
}

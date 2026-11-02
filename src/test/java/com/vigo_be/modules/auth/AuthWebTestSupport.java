package com.vigo_be.modules.auth;

import com.mongodb.client.MongoClient;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

@SpringBootTest(properties = {"logging.level.org.springframework=WARN", "logging.level.root=WARN",
        "debug=false", "spring.devtools.add-properties=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AuthWebTestSupport {
    @MockitoBean protected UserRepository users;
    @MockitoBean protected com.vigo_be.modules.auth.repository.AccountSecurityRepository accountSecurity;
    @MockitoBean protected com.vigo_be.infrastructure.integration.mail.AuthMailSender authMail;
    @MockitoBean protected AuthSessionRepository sessions;
    @MockitoBean protected MongoTemplate mongo;
    @MockitoBean protected MongoClient mongoClient;
    @MockitoBean protected org.springframework.data.mongodb.gridfs.GridFsTemplate gridFs;

    @DynamicPropertySource
    static void jwtSecret(DynamicPropertyRegistry registry) {
        String key = UUID.randomUUID().toString() + UUID.randomUUID();
        registry.add("jwt.secret", () -> key);
    }
}

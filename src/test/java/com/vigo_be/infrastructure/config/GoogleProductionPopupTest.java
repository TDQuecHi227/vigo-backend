package com.vigo_be.infrastructure.config;

import com.vigo_be.modules.auth.AuthWebTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {"app.auth.dev-token-response=false", "app.auth.google.enabled=true"})
class GoogleProductionPopupTest extends AuthWebTestSupport {
    @Autowired MockMvc mvc;

    @Test
    void googleCanBeEnabledWithoutEnablingDevelopmentJsonTokens() throws Exception {
        mvc.perform(get("/api/oauth2/authorization/google").contextPath("/api").header("Accept", "text/html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().exists("Location"));
    }

    @Test
    void invalidProductionCallbackReturnsAnErrorThroughThePopupBridge() throws Exception {
        mvc.perform(get("/api/login/oauth2/code/google").contextPath("/api")
                        .param("state", "untrusted").param("code", "untrusted").header("Accept", "application/json"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("GOOGLE_LOGIN_FAILED")));
    }
}

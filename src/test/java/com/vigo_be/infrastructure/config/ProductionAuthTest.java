package com.vigo_be.infrastructure.config;

import com.vigo_be.modules.auth.AuthWebTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.auth.dev-token-response=false")
class ProductionAuthTest extends AuthWebTestSupport {
    @Autowired MockMvc mvc;

    @Test
    void disabledGoogleLoginExplainsTheFailureToTheBrowserPopup() throws Exception {
        mvc.perform(get("/api/oauth2/authorization/google").contextPath("/api").header("Accept", "text/html"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("GOOGLE_LOGIN_UNAVAILABLE")));
    }

    @Test
    void jsonTokenLoginIsUnavailableWhenDevModeIsDisabled() throws Exception {
        var result = mvc.perform(get("/api/oauth2/authorization/google").contextPath("/api"))
                .andExpect(status().isUnauthorized()).andReturn();
        assertThat(result.getResponse().getHeader("Location")).isNull();
        assertThat(result.getResponse().getCookie("vigo_oauth")).isNull();
        assertThat(result.getRequest().getSession(false)).isNull();
    }
}

package com.vigo_be.modules.auth.security;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.infrastructure.web.JsonResponseWriter;
import com.vigo_be.modules.auth.service.AuthService;
import com.vigo_be.modules.auth.service.GoogleUserService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class GooglePopupResponseTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private GooglePopupResponse popup() {
        return new GooglePopupResponse(mapper, "https://app.example.test", "http://localhost:5173,https://app.example.test");
    }

    @Test
    void defaultsToTheFirstAllowedOriginWithoutHardcodingLocalhost() throws Exception {
        var response = new MockHttpServletResponse();
        new GooglePopupResponse(mapper, "", "https://app.example.test,https://other.example.test")
                .write(response, 401, ApiResponse.error("FAILURE", "Try again"));
        assertThat(response.getContentAsString()).contains("window.opener.postMessage(result, \"https://app.example.test\")");
    }

    @Test
    void rejectsUntrustedOriginsPathsCredentialsAndWildcardTargets() {
        for (String origin : new String[]{"*", "javascript:alert(1)", "https://user:pass@app.example.test",
                "https://app.example.test/path", "https://app.example.test?next=evil", "https://app.example.test#token=evil",
                "https://app.example.test.attacker.test"}) {
            assertThatThrownBy(() -> new GooglePopupResponse(mapper, origin, "https://app.example.test"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void escapesUserControlledScriptMarkupAndUsesANonceAndExactTargetOrigin() throws Exception {
        String name = "</script><script>alert('unsafe')</script>&\u2028\u2029";
        var response = new MockHttpServletResponse();
        popup().write(response, 200, ApiResponse.ok("Google", Map.of("displayName", name, "accessToken", "test-token")));
        String html = response.getContentAsString();
        assertThat(html).doesNotContain(name).contains("\\u003c/script\\u003e", "window.opener.postMessage(result, \"https://app.example.test\")");
        assertThat(html.split("<script", -1)).hasSize(3);
        var nonce = Pattern.compile("<script nonce=\"([A-Za-z0-9_-]+)\">").matcher(html);
        assertThat(nonce.find()).isTrue();
        assertThat(response.getHeader("Content-Security-Policy")).contains("'nonce-" + nonce.group(1) + "'", "frame-ancestors 'none'", "base-uri 'none'").doesNotContain("unsafe-inline");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(response.getHeader("Location")).isNull();
        var payload = Pattern.compile("id=\"vigo-google-result\" type=\"application/json\">(.*?)</script>", Pattern.DOTALL).matcher(html);
        assertThat(payload.find()).isTrue();
        assertThat(mapper.readTree(payload.group(1)).at("/response/data/displayName").asString()).isEqualTo(name);
    }

    @Test
    void productionFailuresUseThePopupBridgeEvenWhenJsonIsRequested() throws Exception {
        var handler = new GoogleLoginHandler(mock(GoogleUserService.class), mock(AuthService.class),
                new JsonResponseWriter(mapper), popup(), false);
        var request = new MockHttpServletRequest();
        request.addHeader("Accept", "application/json");
        var response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("do not expose this detail"));
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("text/html");
        assertThat(response.getContentAsString()).contains("GOOGLE_LOGIN_FAILED").doesNotContain("do not expose this detail");
    }

    @Test
    void developmentJsonCallbacksRemainCompatible() throws Exception {
        var handler = new GoogleLoginHandler(mock(GoogleUserService.class), mock(AuthService.class),
                new JsonResponseWriter(mapper), popup(), true);
        var response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, new BadCredentialsException("failure"));
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(mapper.readTree(response.getContentAsString()).get("code").asString()).isEqualTo("GOOGLE_LOGIN_FAILED");
    }
}

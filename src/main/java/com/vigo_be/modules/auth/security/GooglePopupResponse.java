package com.vigo_be.modules.auth.security;

import com.vigo_be.common.dto.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

@Component
public class GooglePopupResponse {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final ObjectMapper mapper;
    private final String frontendOrigin;

    public GooglePopupResponse(ObjectMapper mapper,
            @Value("${app.auth.google.frontend-origin:}") String frontendOrigin,
            @Value("${app.auth.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        this.mapper = mapper;
        this.frontendOrigin = requireOrigin(frontendOrigin.isBlank() ? allowedOrigins.split(",")[0].trim() : frontendOrigin);
        boolean trusted = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).anyMatch(this.frontendOrigin::equals);
        if (!trusted) throw new IllegalArgumentException("Google frontend origin must be in app.auth.allowed-origins");
    }

    private static String requireOrigin(String value) {
        URI uri = URI.create(value);
        if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty())) {
            throw new IllegalArgumentException("Google frontend origin must be an absolute HTTP(S) origin without a path");
        }
        return uri.toASCIIString();
    }

    private static String scriptSafe(String json) {
        return json.replace("&", "\\u0026").replace("<", "\\u003c").replace(">", "\\u003e")
                .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    public void write(HttpServletResponse response, int status, ApiResponse<?> result) throws IOException {
        byte[] bytes = new byte[18];
        SECURE_RANDOM.nextBytes(bytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String message = scriptSafe(mapper.writeValueAsString(Map.of("type", "vigo:auth:google", "response", result)));
        String target = scriptSafe(mapper.writeValueAsString(frontendOrigin));
        response.setStatus(status);
        response.setContentType("text/html");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy", "default-src 'none'; script-src 'nonce-" + nonce
                + "'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'");
        // Never interpolate user names, errors or tokens into executable JavaScript or a URL.
        response.getWriter().write("""
                <!doctype html><html lang="vi"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <title>ViGo — Đăng nhập Google</title></head><body>
                <h1>Quay lại ViGo để tiếp tục</h1>
                <p id="status">Đang chuyển kết quả đăng nhập. Bạn có thể đóng cửa sổ này sau khi hoàn tất.</p>
                <script id="vigo-google-result" type="application/json">%s</script>
                <script nonce="%s">
                const result = JSON.parse(document.getElementById('vigo-google-result').textContent);
                if (window.opener && !window.opener.closed) {
                    window.opener.postMessage(result, %s);
                    window.close();
                } else {
                    document.getElementById('status').textContent =
                        'Không tìm thấy cửa sổ ViGo ban đầu. Vui lòng đóng cửa sổ này và bắt đầu lại từ ViGo.';
                }
                </script></body></html>
                """.formatted(message, nonce, target));
    }
}

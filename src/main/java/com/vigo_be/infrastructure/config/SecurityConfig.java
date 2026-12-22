package com.vigo_be.infrastructure.config;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.infrastructure.sse.SseDispatchAuthorization;
import com.vigo_be.modules.auth.security.GoogleLoginHandler;
import com.vigo_be.modules.auth.security.GoogleOAuthCodeStore;
import com.vigo_be.infrastructure.security.JwtAuthenticationFilter;
import com.vigo_be.infrastructure.security.OAuthCookieRepository;
import com.vigo_be.infrastructure.web.JsonResponseWriter;
import com.vigo_be.modules.auth.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.web.cors.CorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    OAuthCookieRepository oauthCookieRepository(@Value("${jwt.secret}") String secret,
                                                @Value("${app.auth.secure-cookie:true}") boolean secure,
                                                ObjectMapper mapper) {
        return new OAuthCookieRepository(secret, secure, mapper);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthService auth, JsonResponseWriter json,
                                            @Qualifier("corsConfigurationSource") CorsConfigurationSource cors,
                                            ClientRegistrationRepository clients,
                                            OAuthCookieRepository cookies, GoogleLoginHandler google, GoogleOAuthCodeStore googleCodes,
                                            @Value("${app.auth.google.enabled:${app.auth.dev-token-response:false}}") boolean googleEnabled) throws Exception {
        var noContext = new NullSecurityContextRepository();
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(noContext))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                // API không xác thực bằng cookie; OAuth callback được bảo vệ bằng state/nonce/PKCE.
                .csrf(csrf -> csrf.disable())
                .cors(config -> config.configurationSource(cors))
                .formLogin(form -> form.disable()).httpBasic(basic -> basic.disable()).logout(logout -> logout.disable())
                .authorizeHttpRequests(rules -> rules
                        .requestMatchers(SseDispatchAuthorization::isAuthorizedAsyncDispatch).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/health").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login", "/auth/refresh",
                                "/auth/google/exchange",
                                "/auth/verify-email", "/auth/resend-verification", "/auth/forgot-password", "/auth/reset-password", "/trip-invitations/preview").permitAll()
                        .requestMatchers("/admin/itinerary-templates", "/admin/itinerary-templates/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/itinerary-templates", "/itinerary-templates/**").permitAll()
                        .requestMatchers("/oauth2/**", "/login/oauth2/**")
                        .access((authentication, context) -> new AuthorizationDecision(googleEnabled))
                        .requestMatchers("/admin/users", "/admin/users/**", "/admin/reports", "/admin/reports/**")
                        .hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> {
                            String path = req.getRequestURI().substring(req.getContextPath().length());
                            String accept = req.getHeader("Accept");
                            if ((path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/"))
                                    && accept != null && accept.contains("text/html")) {
                                String code = googleCodes.issueError(HttpStatus.UNAUTHORIZED, "GOOGLE_LOGIN_UNAVAILABLE",
                                        "Đăng nhập Google hiện chưa được bật. Vui lòng dùng email hoặc thử lại sau.");
                                res.sendRedirect(googleCodes.callbackUrl(code));
                            } else json.write(res, 401, ApiResponse.error("UNAUTHORIZED", "Cần đăng nhập bằng JWT"));
                        })
                        .accessDeniedHandler((req, res, ex) -> json.write(res, 403,
                                ApiResponse.error("FORBIDDEN", "Không có quyền truy cập"))))
                .addFilterBefore(new JwtAuthenticationFilter(auth, json), UsernamePasswordAuthenticationFilter.class);

        // Browser callbacks hand the result to the configured frontend origin; JSON stays dev-only.
        if (googleEnabled) {
            var resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
            resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
            http.oauth2Login(oauth -> oauth
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver)
                            .authorizationRequestRepository(cookies))
                    .authorizedClientRepository(discardGoogleTokens())
                    .securityContextRepository(noContext)
                    .successHandler(google)
                    .failureHandler((req, res, ex) -> {
                        cookies.clear(req, res);
                        google.onAuthenticationFailure(req, res, ex);
                    }));
        }
        return http.build();
    }

    // Chỉ cần danh tính Google. Không giữ Google access token, refresh token hoặc tạo HttpSession.
    private OAuth2AuthorizedClientRepository discardGoogleTokens() {
        return new OAuth2AuthorizedClientRepository() {
            @Override public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                    String id, Authentication principal, HttpServletRequest request) { return null; }
            @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
                    HttpServletRequest request, HttpServletResponse response) { }
            @Override public void removeAuthorizedClient(String id, Authentication principal,
                    HttpServletRequest request, HttpServletResponse response) { }
        };
    }
}

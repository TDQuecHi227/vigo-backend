package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.model.AuthSession;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import com.vigo_be.modules.auth.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.bson.types.ObjectId;

@Service
@RequiredArgsConstructor // constructor injection
public class AuthService {
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final JwtService jwt;
    private final SecureRandom random = new SecureRandom();

    // Mỗi lần login tạo một bản ghi và một refresh token riêng, không đè token của thiết bị khác.
    public AuthResponse login(User user, String deviceName) {
        GoogleUserService.requireActive(user);
        String sessionId = new ObjectId().toHexString();
        String refreshToken = newRefreshToken(sessionId);
        Instant now = Instant.now();
        AuthSession session = AuthSession.builder().id(new ObjectId(sessionId)).userId(user.getId())
                .refreshTokenHash(hash(refreshToken)).credentialsVersion(user.getCredentialsVersion())
                .deviceName(shortDeviceName(deviceName))
                .createdAt(now).lastUsedAt(now).build();
        // Ký trước khi lưu: lỗi cấu hình JWT không để lại bản ghi đăng nhập không dùng được.
        AuthResponse response = response(user, sessionId, refreshToken);
        sessions.insert(session);
        return response;
    }

    public AuthResponse refresh(String refreshToken) {
        if (refreshToken == null || !refreshToken.matches("[a-f0-9]{24}\\.[A-Za-z0-9_-]{43}")) {
            throw AuthException.unauthorized();
        }
        String sessionId = refreshToken.substring(0, 24);
        AuthSession session = requireSession(sessionId);
        User user = requireUser(session.getUserId());
        requireCurrentCredentials(user, session);
        String replacement = newRefreshToken(sessionId);
        AuthResponse response = response(user, sessionId, replacement);
        // Query Mongo phải đồng thời khớp id + hash cũ + chưa bị thu hồi.
        if (sessions.rotate(sessionId, hash(refreshToken), hash(replacement)) == null) {
            throw AuthException.unauthorized();
        }
        return response;
    }

    public AuthPrincipal authenticate(String accessToken) {
        var identity = jwt.verifyAccessToken(accessToken);
        var session = requireSession(identity.sessionId());
        if (!session.getUserId().toHexString().equals(identity.userId())) {
            throw AuthException.unauthorized();
        }
        User user = requireUser(session.getUserId());
        requireCurrentCredentials(user, session);
        return new AuthPrincipal(user, identity.sessionId());
    }

    public void logout(ObjectId userId, String sessionId) {
        if (!sessions.revoke(userId, sessionId)) {
            throw new AuthException(HttpStatus.NOT_FOUND, "LOGIN_NOT_FOUND", "Không tìm thấy lần đăng nhập");
        }
    }

    public void logoutAll(ObjectId userId) {
        sessions.revokeAll(userId);
    }

    public List<AuthSession> listSessions(ObjectId userId, int page) {
        if (page < 0 || page > 100_000) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "page phải từ 0 đến 100000");
        }
        return sessions.listActive(userId, page);
    }

    private User requireUser(ObjectId userId) {
        User user = users.findById(userId).orElseThrow(AuthException::unauthorized);
        GoogleUserService.requireActive(user);
        return user;
    }

    private void requireCurrentCredentials(User user, AuthSession session) {
        if (user.getCredentialsVersion() != session.getCredentialsVersion()) {
            throw AuthException.unauthorized();
        }
    }

    private AuthSession requireSession(String id) {
        AuthSession session = sessions.findActive(id);
        if (session == null) {
            throw AuthException.unauthorized();
        }
        return session;
    }

    private AuthResponse response(User user, String sessionId, String refreshToken) {
        return new AuthResponse(jwt.createAccessToken(user.getId().toHexString(), sessionId), refreshToken,
                "Bearer", jwt.expiresInSeconds(), sessionId, AuthResponse.UserInfo.from(user));
    }

    private String newRefreshToken(String sessionId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return sessionId + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String shortDeviceName(String name) {
        return name == null || name.isBlank() ? "Unknown device" : name.substring(0, Math.min(name.length(), 200));
    }
}

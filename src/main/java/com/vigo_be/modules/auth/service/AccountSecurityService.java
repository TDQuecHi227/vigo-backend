package com.vigo_be.modules.auth.service;

import com.vigo_be.infrastructure.integration.mail.AuthMailSender;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository;
import com.vigo_be.modules.auth.repository.AccountSecurityRepository.Purpose;
import com.vigo_be.modules.auth.repository.AuthSessionRepository;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class AccountSecurityService {
    private static final Logger log = LoggerFactory.getLogger(AccountSecurityService.class);
    private final UserRepository users;
    private final AccountSecurityRepository security;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder passwords;
    private final AuthMailSender mail;
    private final String verifyUrl;
    private final String resetUrl;
    private final long verifySeconds;
    private final long resetSeconds;
    private final long cooldownSeconds;
    private final SecureRandom random = new SecureRandom();

    public AccountSecurityService(UserRepository users, AccountSecurityRepository security,
                                  AuthSessionRepository sessions, PasswordEncoder passwords, AuthMailSender mail,
                                  @Value("${app.auth.email.verify-url}") String verifyUrl,
                                  @Value("${app.auth.email.reset-url}") String resetUrl,
                                  @Value("${app.auth.email.verification-seconds:86400}") long verifySeconds,
                                  @Value("${app.auth.email.reset-seconds:900}") long resetSeconds,
                                  @Value("${app.auth.email.cooldown-seconds:60}") long cooldownSeconds) {
        this.users = users;
        this.security = security;
        this.sessions = sessions;
        this.passwords = passwords;
        this.mail = mail;
        this.verifyUrl = validateUrl(verifyUrl);
        this.resetUrl = validateUrl(resetUrl);
        if (verifySeconds < 1 || resetSeconds < 1 || cooldownSeconds < 1) {
            throw new IllegalArgumentException("Email token lifetimes and cooldown must be positive");
        }
        this.verifySeconds = verifySeconds;
        this.resetSeconds = resetSeconds;
        this.cooldownSeconds = cooldownSeconds;
    }

    public void requireMailConfigured() { mail.requireConfigured(); }

    public void sendRegistrationVerification(User user) { issue(user, Purpose.VERIFY_EMAIL); }

    public void resendVerification(String email) { request(email, Purpose.VERIFY_EMAIL); }

    public void forgotPassword(String email) { request(email, Purpose.RESET_PASSWORD); }

    private void request(String email, Purpose purpose) {
        User user = users.findByEmail(email.trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (!isActiveLocal(user) || (purpose == Purpose.VERIFY_EMAIL && user.getEmailVerifiedAt() != null)) { return; }
        try {
            issue(user, purpose);
        } catch (AuthException ex) {
            // Phản hồi công khai giống nhau dù không có tài khoản hoặc SMTP bị lỗi.
            log.warn("Could not deliver account email; code={}", ex.getCode());
        }
    }

    private void issue(User user, Purpose purpose) {
        mail.requireConfigured();
        Instant now = Instant.now();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = user.getId().toHexString() + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = hash(token);
        long lifetime = purpose == Purpose.VERIFY_EMAIL ? verifySeconds : resetSeconds;
        if (!security.issue(user, purpose, new User.EmailToken(hash, now.plusSeconds(lifetime), now),
                now.minusSeconds(cooldownSeconds))) { return; }
        boolean verifying = purpose == Purpose.VERIFY_EMAIL;
        String url = (verifying ? verifyUrl : resetUrl) + "#token=" + token;
        try {
            mail.send(user.getEmail(), verifying ? "Xác minh email ViGo" : "Đặt lại mật khẩu ViGo",
                    (verifying ? "Xác minh email của bạn" : "Đặt lại mật khẩu của bạn") + ":\n" + url
                            + "\n\nLink có hiệu lực " + lifetime / 60 + " phút và chỉ dùng một lần."
                            + "\nNếu bạn không yêu cầu, hãy bỏ qua email này.");
        } catch (AuthException ex) {
            security.clearFailedDelivery(user.getId(), purpose, hash);
            throw ex;
        }
    }

    public void verifyEmail(String token) {
        ObjectId id = tokenUserId(token);
        if (security.verifyEmail(id, hash(token), Instant.now()) == null) { throw invalidToken(); }
    }

    public void resetPassword(String token, String newPassword) {
        PasswordPolicy.validate(newPassword, true);
        User user = users.findById(tokenUserId(token)).orElseThrow(this::invalidToken);
        Instant now = Instant.now();
        User.EmailToken reset = user.getPasswordReset();
        if (!isActiveLocal(user) || reset == null
                || !hash(token).equals(reset.hash()) || !reset.expiresAt().isAfter(now)) { throw invalidToken(); }
        requireDifferentPassword(user, newPassword);
        if (security.resetPassword(user, hash(token), passwords.encode(newPassword), Instant.now()) == null) {
            throw invalidToken();
        }
        revokeSessions(user.getId());
    }

    public void changePassword(ObjectId userId, String currentPassword, String newPassword) {
        PasswordPolicy.validate(currentPassword, false);
        PasswordPolicy.validate(newPassword, true);
        User user = users.findById(userId).orElseThrow(AuthException::unauthorized);
        if (!isActiveLocal(user)
                || !passwords.matches(currentPassword, user.getPasswordHash())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Mật khẩu hiện tại không đúng");
        }
        requireDifferentPassword(user, newPassword);
        if (security.changePassword(user, passwords.encode(newPassword), Instant.now()) == null) {
            throw new AuthException(HttpStatus.CONFLICT, "CREDENTIALS_CHANGED", "Thông tin tài khoản đã thay đổi. Vui lòng đăng nhập lại");
        }
        revokeSessions(userId);
    }

    private void revokeSessions(ObjectId userId) {
        // credentialsVersion đã vô hiệu hóa phiên ở cùng lần ghi mật khẩu, kể cả khi cleanup lỗi.
        try { sessions.revokeAll(userId); }
        catch (org.springframework.dao.DataAccessException ex) { log.warn("Could not clean up invalidated sessions"); }
    }

    private void requireDifferentPassword(User user, String password) {
        if (passwords.matches(password, user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "PASSWORD_UNCHANGED", "Mật khẩu mới phải khác mật khẩu hiện tại");
        }
    }

    private boolean isActiveLocal(User user) {
        return user != null && user.getAuthProvider() == User.AuthProvider.LOCAL
                && user.getStatus() == User.UserStatus.ACTIVE && user.getPasswordHash() != null;
    }

    private ObjectId tokenUserId(String token) {
        if (token == null || !token.matches("[a-f0-9]{24}\\.[A-Za-z0-9_-]{43}")) { throw invalidToken(); }
        return new ObjectId(token.substring(0, 24));
    }

    private AuthException invalidToken() {
        return new AuthException(HttpStatus.BAD_REQUEST, "INVALID_OR_EXPIRED_TOKEN", "Link không hợp lệ, đã hết hạn hoặc đã được sử dụng");
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 unavailable", ex); }
    }

    private String validateUrl(String url) {
        URI uri = URI.create(url);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawFragment() != null || uri.getRawQuery() != null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Email link URL must be an absolute HTTP(S) URL without query, fragment or credentials");
        }
        return url;
    }
}

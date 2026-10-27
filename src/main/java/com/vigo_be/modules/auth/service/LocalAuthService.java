package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

@Service
public class LocalAuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthService auth;
    private final String dummyPasswordHash;

    public LocalAuthService(UserRepository users, PasswordEncoder passwords, AuthService auth) {
        this.users = users;
        this.passwords = passwords;
        this.auth = auth;
        // Vẫn chạy kiểm tra BCrypt khi email không tồn tại, tránh trả lỗi quá nhanh.
        this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
    }

    public User register(String displayName, String email, String password) {
        validatePassword(password, true);
        String normalizedEmail = normalizeEmail(email);
        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw emailAlreadyUsed();
        }
        User user = User.builder()
                .displayName(displayName.trim())
                .email(normalizedEmail)
                .passwordHash(passwords.encode(password))
                .authProvider(User.AuthProvider.LOCAL)
                .status(User.UserStatus.ACTIVE)
                .systemRole(User.SystemRole.USER)
                .build();
        try {
            return users.save(user);
        } catch (DuplicateKeyException ex) {
            // Unique index vẫn bảo vệ email khi hai request đăng ký cùng lúc.
            throw emailAlreadyUsed();
        }
    }

    public AuthResponse login(String email, String password, String deviceName) {
        validatePassword(password, false);
        User user = users.findByEmail(normalizeEmail(email)).orElse(null);
        boolean localAccount = user != null && user.getAuthProvider() == User.AuthProvider.LOCAL
                && user.getPasswordHash() != null && !user.getPasswordHash().isBlank();
        String storedHash = localAccount ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwords.matches(password, storedHash);
        if (!localAccount || !passwordMatches) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        // Dùng lại việc chặn tài khoản LOCKED và cấp token theo thiết bị của Google login.
        return auth.login(user, deviceName);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePassword(String password, boolean registering) {
        if (password == null || password.isBlank() || (registering && password.length() < 8)
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD",
                    "Mật khẩu đăng ký cần ít nhất 8 ký tự; mật khẩu không được vượt quá 72 byte UTF-8");
        }
    }

    private AuthException emailAlreadyUsed() {
        return new AuthException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "Email đã được sử dụng");
    }
}

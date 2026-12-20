package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.dto.AuthResponse;
import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
public class LocalAuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthService auth;
    private final AccountSecurityService accountSecurity;
    private final String dummyPasswordHash;

    public LocalAuthService(UserRepository users, PasswordEncoder passwords, AuthService auth, AccountSecurityService accountSecurity) {
        this.users = users;
        this.passwords = passwords;
        this.auth = auth;
        this.accountSecurity = accountSecurity;
        // Vẫn chạy kiểm tra BCrypt khi email không tồn tại, tránh trả lỗi quá nhanh.
        this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
    }

    public User register(String displayName, String email, String password) {
        PasswordPolicy.validate(password, true);
        String normalizedEmail = normalizeEmail(email);
        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw emailAlreadyUsed();
        }
        accountSecurity.requireMailConfigured();
        User user = User.builder()
                .displayName(displayName.trim())
                .email(normalizedEmail)
                .passwordHash(passwords.encode(password))
                .authProvider(User.AuthProvider.LOCAL)
                .status(User.UserStatus.PENDING_VERIFICATION)
                .systemRole(User.SystemRole.USER)
                .build();
        User saved;
        try {
            saved = users.save(user);
        } catch (DuplicateKeyException ex) {
            // Unique index vẫn bảo vệ email khi hai request đăng ký cùng lúc.
            throw emailAlreadyUsed();
        }
        accountSecurity.sendRegistrationVerification(saved);
        return saved;
    }

    public AuthResponse login(String email, String password, String deviceName) {
        PasswordPolicy.validate(password, false);
        User user = users.findByEmail(normalizeEmail(email)).orElse(null);
        boolean localAccount = user != null && user.getAuthProvider() == User.AuthProvider.LOCAL
                && user.getPasswordHash() != null && !user.getPasswordHash().isBlank();
        String storedHash = localAccount ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwords.matches(password, storedHash);
        if (!localAccount || !passwordMatches) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        // Dùng lại việc chặn tài khoản LOCKED và cấp token theo thiết bị của Google login.
        if (user.getEmailVerifiedAt() == null || user.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
            throw new AuthException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Vui lòng xác minh email trước khi đăng nhập");
        }
        return auth.login(user, deviceName);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private AuthException emailAlreadyUsed() {
        return new AuthException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "Email đã được sử dụng");
    }
}

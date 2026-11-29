package com.vigo_be.modules.auth.service;

import com.vigo_be.modules.auth.exception.AuthException;
import com.vigo_be.modules.user.model.User;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class GoogleUserService {
    private final UserRepository users;

    public User findOrCreate(String issuer, String subject, String email, String displayName, boolean emailVerified) {
        if (!("https://accounts.google.com".equals(issuer) || "accounts.google.com".equals(issuer))
                || subject == null || subject.isBlank() || subject.length() > 255
                || email == null || email.isBlank() || email.length() > 320 || !emailVerified) {
            throw AuthException.unauthorized();
        }
        String canonicalIssuer = "https://accounts.google.com";
        var existing = users.findByGoogleIssuerAndGoogleSubject(canonicalIssuer, subject);
        if (existing.isPresent()) {
            requireActive(existing.get());
            return existing.get();
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw linkRequired();
        }
        User user = User.builder().email(normalizedEmail).displayName(displayName).emailVerifiedAt(java.time.Instant.now())
                .googleIssuer(canonicalIssuer).googleSubject(subject)
                .authProvider(User.AuthProvider.GOOGLE).status(User.UserStatus.ACTIVE).systemRole(User.SystemRole.USER).build();
        try {
            return users.save(user);
        } catch (DuplicateKeyException ex) {
            // Hai callback có thể cùng tạo user. Unique index quyết định request nào thắng.
            User winner = users.findByGoogleIssuerAndGoogleSubject(canonicalIssuer, subject)
                    .orElseThrow(GoogleUserService::linkRequired);
            requireActive(winner);
            return winner;
        }
    }

    public static void requireActive(User user) {
        if (user.getStatus() != User.UserStatus.ACTIVE) {
            throw new AuthException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản không hoạt động");
        }
    }

    private static AuthException linkRequired() {
        return new AuthException(HttpStatus.CONFLICT, "ACCOUNT_LINK_REQUIRED",
                "Email đã có tài khoản. Cần đăng nhập tài khoản hiện có để liên kết Google");
    }
}

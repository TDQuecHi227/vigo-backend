package com.vigo_be.modules.itinerary.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import tools.jackson.databind.ObjectMapper;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ItineraryPreviewTokenService {

    private final byte[] secretKeyBytes;
    private final ObjectMapper objectMapper;

    public ItineraryPreviewTokenService(
            @Value("${jwt.secret}") String secret,
            ObjectMapper objectMapper
    ) {
        this.secretKeyBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    public record ItemDeletionClaims(
            String purpose,
            String actorId,
            String tripId,
            String itemId,
            long itemVersion,
            long collaborationVersion,
            long voteCount,
            long commentCount,
            Instant expiresAt
    ) {
    }

    public String generateItemDeletionToken(
            String actorId,
            String tripId,
            String itemId,
            long itemVersion,
            long collaborationVersion,
            long voteCount,
            long commentCount,
            Instant expiresAt
    ) {
        ItemDeletionClaims claims = new ItemDeletionClaims(
                "ITEM_DELETION",
                actorId,
                tripId,
                itemId,
                itemVersion,
                collaborationVersion,
                voteCount,
                commentCount,
                expiresAt
        );

        try {
            byte[] payloadBytes = objectMapper.writeValueAsBytes(claims);
            String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes);
            String signature = sign(encodedPayload);
            return encodedPayload + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo preview token", ex);
        }
    }

    public ItemDeletionClaims parseAndVerifyItemDeletionToken(String token) {
        if (token == null || token.isBlank()) {
            throw new ItineraryConflictException(
                    "CONFIRMATION_REQUIRED",
                    "Cần xác nhận preview trước khi xóa."
            );
        }

        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        String encodedPayload = parts[0];
        String signature = parts[1];

        String expectedSignature = sign(encodedPayload);
        if (!MessageDigest.isEqual(
                signature.getBytes(StandardCharsets.UTF_8),
                expectedSignature.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        ItemDeletionClaims claims;
        try {
            byte[] payloadBytes = Base64.getUrlDecoder().decode(encodedPayload);
            claims = objectMapper.readValue(payloadBytes, ItemDeletionClaims.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        if (!"ITEM_DELETION".equals(claims.purpose())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mục đích token không hợp lệ"
            );
        }

        if (claims.expiresAt() == null || Instant.now().isAfter(claims.expiresAt())) {
            throw new ItineraryConflictException(
                    "PREVIEW_STALE",
                    "Preview đã hết hạn. Vui lòng tải lại preview."
            );
        }

        return claims;
    }

    public record DateRangeClaims(
            String purpose,
            String actorId,
            String tripId,
            Instant newStartDate,
            Instant newEndDate,
            long collaborationVersion,
            List<String> removedDayIds,
            List<String> removedItemIds,
            long voteCount,
            long commentCount,
            Instant expiresAt
    ) {
    }

    public String generateDateRangeToken(
            String actorId,
            String tripId,
            Instant newStartDate,
            Instant newEndDate,
            long collaborationVersion,
            List<String> removedDayIds,
            List<String> removedItemIds,
            long voteCount,
            long commentCount,
            Instant expiresAt
    ) {
        DateRangeClaims claims = new DateRangeClaims(
                "DATE_RANGE_CHANGE",
                actorId,
                tripId,
                newStartDate,
                newEndDate,
                collaborationVersion,
                removedDayIds == null ? List.of() : removedDayIds,
                removedItemIds == null ? List.of() : removedItemIds,
                voteCount,
                commentCount,
                expiresAt
        );

        try {
            byte[] payloadBytes = objectMapper.writeValueAsBytes(claims);
            String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes);
            String signature = sign(encodedPayload);
            return encodedPayload + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo preview token", ex);
        }
    }

    public DateRangeClaims parseAndVerifyDateRangeToken(String token) {
        if (token == null || token.isBlank()) {
            throw new ItineraryConflictException(
                    "CONFIRMATION_REQUIRED",
                    "Cần xác nhận preview trước khi áp dụng đổi khoảng ngày."
            );
        }

        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        String encodedPayload = parts[0];
        String signature = parts[1];

        String expectedSignature = sign(encodedPayload);
        if (!MessageDigest.isEqual(
                signature.getBytes(StandardCharsets.UTF_8),
                expectedSignature.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        DateRangeClaims claims;
        try {
            byte[] payloadBytes = Base64.getUrlDecoder().decode(encodedPayload);
            claims = objectMapper.readValue(payloadBytes, DateRangeClaims.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không hợp lệ"
            );
        }

        if (!"DATE_RANGE_CHANGE".equals(claims.purpose())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mục đích token không hợp lệ"
            );
        }

        if (claims.expiresAt() == null || Instant.now().isAfter(claims.expiresAt())) {
            throw new ItineraryConflictException(
                    "PREVIEW_STALE",
                    "Preview đã hết hạn. Vui lòng tải lại preview."
            );
        }

        return claims;
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretKeyBytes, "HmacSHA256"));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("Lỗi khi ký token", ex);
        }
    }
}

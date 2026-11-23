package com.vigo_be.modules.interaction.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

import com.vigo_be.modules.interaction.dto.request.AddVoteOptionRequest;
import com.vigo_be.modules.interaction.dto.response.AddVoteOptionResult;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.VoteRequest;
import com.vigo_be.modules.interaction.repository.VoteRequestRepository;
import com.vigo_be.modules.interaction.repository.VoteRequestWriteRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoteRequestService {

    private final VoteRequestRepository requests;
    private final VoteRequestWriteRepository requestWrites;

    public String requestId(ObjectId actorId, ObjectId tripId, ObjectId itemId, String key) {
        return requestId(actorId, "/trips/" + tripId.toHexString()
                + "/items/" + itemId.toHexString() + "/vote-options", key);
    }

    public String requestId(ObjectId actorId, String route, String key) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw InteractionException.invalidInput("Idempotency-Key là bắt buộc và không được vượt quá 128 ký tự.");
        }
        return hash(actorId.toHexString(), "POST", route, key);
    }

    public String fingerprint(Object... values) {
        String[] strings = new String[values.length];
        for (int index = 0; index < values.length; index++) {
            strings[index] = Objects.toString(values[index], "null");
        }
        return hash(strings);
    }

    public VoteRequest findStored(String requestId, String payloadHash, Instant now) {
        VoteRequest previous = requests.findById(requestId).orElse(null);
        if (previous == null) {
            return null;
        }
        if (previous.getExpiresAt() == null || previous.getResponse() == null) {
            throw InteractionException.dataNotReady();
        }
        if (!previous.getExpiresAt().isAfter(now)) {
            return null;
        }
        if (!payloadHash.equals(previous.getPayloadHash())) {
            throw InteractionException.idempotencyKeyReused();
        }
        return previous;
    }

    public void saveStored(VoteRequest request, Instant now) {
        request.setCreatedAt(now);
        request.setExpiresAt(now.plusSeconds(86400));
        requestWrites.saveResult(request, now);
    }

    public String payloadHash(AddVoteOptionRequest request) {
        String placeId = InteractionValidation.parseId(request.getPlaceId(), "placeId").toHexString();
        return hash(placeId, Objects.toString(request.getExpiresAt(), "null"),
                Objects.toString(request.getRunoffDurationSeconds(), "null"),
                Objects.toString(request.getExpectedVersion(), "null"));
    }

    public AddVoteOptionResult findReplay(String requestId, String payloadHash, Instant now) {
        VoteRequest previous = requests.findById(requestId).orElse(null);
        if (previous == null) {
            return null;
        }
        if (previous.getExpiresAt() == null) {
            throw InteractionException.dataNotReady();
        }
        if (!previous.getExpiresAt().isAfter(now)) {
            return null;
        }
        if (!payloadHash.equals(previous.getPayloadHash())) {
            throw InteractionException.idempotencyKeyReused();
        }
        if (previous.getResponse() == null || (previous.getStatusCode() != 200 && previous.getStatusCode() != 201)) {
            throw InteractionException.dataNotReady();
        }
        return new AddVoteOptionResult(previous.getResponse(), previous.getStatusCode() == 201);
    }

    // Caller phải cùng transaction với ghi Vote; không ghi record retry ở transaction riêng.
    public void saveResult(String requestId, String payloadHash, ObjectId actorId, ObjectId tripId,
                           ObjectId itemId, AddVoteOptionResult result, Instant now) {
        VoteRequest request = new VoteRequest();
        request.setId(requestId);
        request.setActorUserId(actorId);
        request.setTripId(tripId);
        request.setItemId(itemId);
        request.setPayloadHash(payloadHash);
        request.setStatusCode(result.isCreatedVote() ? 201 : 200);
        request.setResponse(result.getVote());
        request.setCreatedAt(now);
        request.setExpiresAt(now.plusSeconds(86400));
        requestWrites.saveResult(request, now);
    }

    private String hash(String... values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String value : values) {
                // Length-prefix tránh hai nhóm giá trị khác nhau tạo cùng chuỗi ghép.
                byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}

package com.vigo_be.modules.photo.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.mongodb.MongoException;
import com.vigo_be.infrastructure.integration.cloudinary.CloudinarySettings;
import com.vigo_be.modules.photo.dto.TripPhotoResponse;
import com.vigo_be.modules.photo.model.TripPhoto;
import com.vigo_be.modules.photo.repository.TripPhotoRepository;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripWriteFence;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TripPhotoService {
    private static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final long DOWNLOAD_URL_LIFETIME_SECONDS = 300;
    private static final int MAX_CAPTION_LENGTH = 500;

    private final Cloudinary cloudinary;
    private final CloudinarySettings cloudinarySettings;
    private final TripPhotoRepository photos;
    private final TripRepository trips;
    private final TripMemberRepository members;
    private final TripWriteFence tripWriteFence;
    private final MongoTransactionManager mongoTransactionManager;
    private final TripPhotoCleanup photoCleanup;

    public List<TripPhotoResponse> listPhotos(String tripId, String itemId, String currentUserId) {
        ObjectId parsedTripId = parseId(tripId, "tripId");
        ObjectId parsedItemId = parseId(itemId, "itemId");
        ObjectId actorId = parseId(currentUserId, "userId");

        requireMember(parsedTripId, actorId);
        requireItem(parsedTripId, parsedItemId);
        cloudinarySettings.requireEnabled();

        List<TripPhotoResponse> result = new ArrayList<>();
        for (TripPhoto photo : photos.findByTripIdAndItineraryItemIdOrderByCreatedAtDesc(
                parsedTripId, parsedItemId)) {
            result.add(toResponse(photo));
        }
        return result;
    }

    public TripPhotoResponse uploadPhoto(
            String tripId,
            String itemId,
            String currentUserId,
            MultipartFile file,
            String caption) {
        ObjectId parsedTripId = parseId(tripId, "tripId");
        ObjectId parsedItemId = parseId(itemId, "itemId");
        ObjectId actorId = parseId(currentUserId, "userId");
        TripMember member = requireMember(parsedTripId, actorId);
        requireCanUpload(member);
        requireItem(parsedTripId, parsedItemId);
        cloudinarySettings.requireEnabled();

        String normalizedCaption = normalizeCaption(caption);
        String expectedFormat = validateImage(file);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không đọc được nội dung ảnh.");
        }

        Map<?, ?> uploaded;
        try {
            uploaded = cloudinary.uploader().upload(bytes, ObjectUtils.asMap(
                    "resource_type", "image",
                    "type", "authenticated",
                    "folder", cloudinarySettings.getUploadFolder() + "/"
                            + parsedTripId.toHexString() + "/" + parsedItemId.toHexString(),
                    "unique_filename", true,
                    "overwrite", false,
                    "allowed_formats", List.of("jpg", "jpeg", "png", "webp"),
                    "tags", List.of("vigo-trip-photo")));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể tải ảnh lên Cloudinary. Vui lòng thử lại.");
        }

        String publicId = stringValue(uploaded.get("public_id"));
        String returnedFormat = stringValue(uploaded.get("format"));
        if (publicId == null || returnedFormat == null
                || !expectedFormat.equals(normalizeFormat(returnedFormat))) {
            deleteUploadedAsset(publicId);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Cloudinary trả về thông tin ảnh không hợp lệ.");
        }

        TripPhoto photo = new TripPhoto();
        photo.setId(new ObjectId());
        photo.setTripId(parsedTripId);
        photo.setItineraryItemId(parsedItemId);
        photo.setUploaderUserId(actorId);
        photo.setCloudinaryPublicId(publicId);
        photo.setFormat(normalizeFormat(returnedFormat));
        photo.setFileSizeBytes(numberValue(uploaded.get("bytes"), bytes.length));
        photo.setWidth(integerValue(uploaded.get("width")));
        photo.setHeight(integerValue(uploaded.get("height")));
        photo.setCaption(normalizedCaption);
        photo.setCreatedAt(Instant.now());

        try {
            new TransactionTemplate(mongoTransactionManager).executeWithoutResult(status -> {
                if (!tripWriteFence.touchExistingTrip(parsedTripId)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi.");
                }
                requireCanUpload(requireMember(parsedTripId, actorId));
                requireItem(parsedTripId, parsedItemId);
                photos.insert(photo);
            });
        } catch (RuntimeException ex) {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(ex);
            if (!(cause instanceof MongoException failure
                    && failure.hasErrorLabel(MongoException.UNKNOWN_TRANSACTION_COMMIT_RESULT_LABEL))) {
                deleteUploadedAsset(publicId);
            }
            throw ex;
        }

        return toResponse(photo);
    }

    public void deletePhoto(String tripId, String itemId, String photoId, String currentUserId) {
        ObjectId parsedTripId = parseId(tripId, "tripId");
        ObjectId parsedItemId = parseId(itemId, "itemId");
        ObjectId parsedPhotoId = parseId(photoId, "photoId");
        ObjectId actorId = parseId(currentUserId, "userId");
        TripMember member = requireMember(parsedTripId, actorId);
        if (member.getRole() == TripMember.TripRole.VIEWER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Người xem không được xóa ảnh.");
        }

        TripPhoto photo = photos.findByIdAndTripIdAndItineraryItemId(
                parsedPhotoId, parsedTripId, parsedItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy ảnh trong hoạt động này."));

        boolean organizer = member.getRole() == TripMember.TripRole.ORGANIZER;
        boolean uploader = actorId.equals(photo.getUploaderUserId());
        if (!organizer && !uploader) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Chỉ người tải ảnh lên hoặc organizer mới được xóa ảnh.");
        }

        photoCleanup.destroyAsset(photo.getCloudinaryPublicId());
        photos.delete(photo);
    }

    private TripPhotoResponse toResponse(TripPhoto photo) {
        Instant expiresAt = Instant.now().plusSeconds(DOWNLOAD_URL_LIFETIME_SECONDS);
        String downloadUrl;
        try {
            downloadUrl = cloudinary.privateDownload(
                    photo.getCloudinaryPublicId(),
                    photo.getFormat(),
                    new HashMap<>(Map.<String, Object>of(
                        "resource_type", "image",
                        "type", "authenticated",
                        "expires_at", expiresAt.getEpochSecond())));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể tạo liên kết xem ảnh tạm thời.");
        }

        return new TripPhotoResponse(
                photo.getId().toHexString(),
                photo.getTripId().toHexString(),
                photo.getItineraryItemId().toHexString(),
                photo.getUploaderUserId().toHexString(),
                downloadUrl,
                photo.getFormat(),
                photo.getFileSizeBytes(),
                photo.getWidth(),
                photo.getHeight(),
                photo.getCaption(),
                photo.getCreatedAt(),
                expiresAt);
    }

    private TripMember requireMember(ObjectId tripId, ObjectId actorId) {
        TripMember member = members.findByTripIdAndUserId(tripId, actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Bạn không phải thành viên của chuyến đi này."));
        if (member.getRole() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Vai trò thành viên chuyến đi chưa hợp lệ.");
        }
        return member;
    }

    private void requireCanUpload(TripMember member) {
        if (member.getRole() != TripMember.TripRole.ORGANIZER
                && member.getRole() != TripMember.TripRole.MEMBER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Viewer chỉ được xem ảnh, không được tải ảnh lên.");
        }
    }

    private void requireItem(ObjectId tripId, ObjectId itemId) {
        Trip trip = trips.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi."));
        if (trip.getItineraryDays() != null) {
            for (ItineraryDay day : trip.getItineraryDays()) {
                if (day.getItems() == null) {
                    continue;
                }
                for (ItineraryItem item : day.getItems()) {
                    if (itemId.equals(item.getId())) {
                        return;
                    }
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Không tìm thấy hoạt động trong chuyến đi.");
    }

    private String validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bạn cần chọn một ảnh.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "Ảnh không được vượt quá 10 MB.");
        }

        String contentType = file.getContentType();
        if (contentType == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP.");
        }
        return switch (contentType.toLowerCase(Locale.ROOT)) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP.");
        };
    }

    private String normalizeCaption(String caption) {
        if (caption == null || caption.isBlank()) {
            return "";
        }
        String normalized = caption.strip();
        if (normalized.length() > MAX_CAPTION_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Chú thích ảnh không được dài quá 500 ký tự.");
        }
        return normalized;
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }

    private String normalizeFormat(String format) {
        if (format == null) {
            return null;
        }
        return "jpeg".equalsIgnoreCase(format) ? "jpg" : format.toLowerCase(Locale.ROOT);
    }

    private String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private long numberValue(Object value, long fallback) {
        return value instanceof Number number ? number.longValue() : fallback;
    }

    private Integer integerValue(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private void deleteUploadedAsset(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }
        try {
            cloudinary.uploader().destroy(publicId, ObjectUtils.asMap(
                    "resource_type", "image",
                    "type", "authenticated"));
        } catch (Exception ignored) {
            // Keep the original failure; the orphaned public ID can be cleaned from
            // Cloudinary later.
        }
    }

    private void destroyAsset(String publicId) {
        try {
            Map<?, ?> result = cloudinary.uploader().destroy(
                    publicId, ObjectUtils.asMap(
                            "resource_type", "image",
                            "type", "authenticated"));
            String status = stringValue(result.get("result"));
            if (!"ok".equalsIgnoreCase(status)
                    && !"not found".equalsIgnoreCase(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Cloudinary chưa xác nhận xóa ảnh.");
            }
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể xóa ảnh khỏi Cloudinary. Vui lòng thử lại.");
        }
    }
}

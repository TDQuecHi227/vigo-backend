package com.vigo_be.modules.photo.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.vigo_be.infrastructure.integration.cloudinary.CloudinarySettings;
import com.vigo_be.modules.photo.model.PendingPhotoDeletion;
import com.vigo_be.modules.photo.model.TripPhoto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TripPhotoCleanup {
    private static final int BATCH_SIZE = 20;
    private static final Duration RETRY_DELAY = Duration.ofMinutes(5);

    private final MongoTemplate mongo;
    private final Cloudinary cloudinary;
    private final CloudinarySettings cloudinarySettings;

    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void deleteForTrip(ObjectId tripId) {
        queueAndRemove(Query.query(Criteria.where("tripId").is(tripId)));
    }

    @Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
    public void deleteForItems(ObjectId tripId, List<ObjectId> itemIds) {
        queueAndRemove(Query.query(Criteria.where("tripId").is(tripId).and("itineraryItemId").in(itemIds)));
    }

    private void queueAndRemove(Query query) {
        Query publicIds = Query.of(query);
        publicIds.fields().include("_id").include("cloudinaryPublicId");
        Instant now = Instant.now();
        List<PendingPhotoDeletion> pending = mongo.find(publicIds, TripPhoto.class).stream()
                .filter(photo -> photo.getCloudinaryPublicId() != null && !photo.getCloudinaryPublicId().isBlank())
                .map(photo -> new PendingPhotoDeletion(photo.getId(), photo.getCloudinaryPublicId(), now))
                .toList();
        if (!pending.isEmpty()) {
            mongo.insert(pending, PendingPhotoDeletion.class);
        }
        mongo.remove(query, TripPhoto.class);
    }

    void queueFailedUploadDeletion(String publicId) {
        mongo.insert(new PendingPhotoDeletion(new ObjectId(), publicId, Instant.now()));
    }

    @Scheduled(fixedDelay = 30_000)
    public void processPendingDeletions() {
        if (!cloudinarySettings.isEnabled()) {
            return;
        }
        for (int i = 0; i < BATCH_SIZE; i++) {
            Instant now = Instant.now();
            Query due = Query.query(Criteria.where("nextAttemptAt").lte(now))
                    .with(Sort.by("nextAttemptAt"));
            // Đặt lại thời gian trước khi gọi Cloudinary để các máy chủ không cùng lấy một tác vụ.
            // Nếu tiến trình dừng giữa chừng, tác vụ đến hạn sẽ được thử lại.
            PendingPhotoDeletion deletion = mongo.findAndModify(due,
                    new Update().set("nextAttemptAt", now.plus(RETRY_DELAY)), PendingPhotoDeletion.class);
            if (deletion == null) {
                return;
            }
            try {
                destroyAsset(deletion.publicId());
                mongo.remove(deletion);
            } catch (RuntimeException exception) {
                log.warn("Photo deletion will be retried: photoId={}, errorType={}",
                        deletion.id(), exception.getClass().getSimpleName());
            }
        }
    }

    void destroyAsset(String publicId) {
        cloudinarySettings.requireEnabled();
        try {
            var result = cloudinary.uploader().destroy(publicId, ObjectUtils.asMap(
                    "resource_type", "image", "type", "authenticated", "invalidate", true));
            String status = String.valueOf(result.get("result"));
            if (!"ok".equalsIgnoreCase(status) && !"not found".equalsIgnoreCase(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Cloudinary chưa xác nhận xóa ảnh.");
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể xóa ảnh khỏi Cloudinary. Vui lòng thử lại.", exception);
        }
    }
}

package com.vigo_be.modules.interaction.service.contract;

import org.bson.types.ObjectId;

/**
 * Điểm kết nối B cần từ A; chưa có bean production ở đợt 1.
 * Implementation phải kiểm tra membership hiện hành và item thuộc đúng Trip.
 * Khi được gọi trong transaction ghi của B, phải tham gia transaction đó.
 */
public interface ItineraryAccess {

    InteractionItem requireReadableItem(ObjectId tripId, ObjectId itemId, ObjectId actorUserId);

    InteractionItem requireWritableItem(ObjectId tripId, ObjectId itemId, ObjectId actorUserId);

    // Chỉ gọi nội bộ sau khi B xác định option được phép chốt, không phải API gán place tùy ý.
    InteractionItem confirmPlace(ObjectId tripId, ObjectId itemId, ObjectId actorUserId,
                                 ObjectId placeId, long expectedItemVersion);
}

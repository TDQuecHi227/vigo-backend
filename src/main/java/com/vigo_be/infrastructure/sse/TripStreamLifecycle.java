package com.vigo_be.infrastructure.sse;

import org.bson.types.ObjectId;

/** Hook nội bộ; chỉ đóng stream khi transaction thay đổi quyền/xóa Trip đã commit. */
public interface TripStreamLifecycle {

    void closeUserAfterCommit(ObjectId tripId, ObjectId userId);

    void closeTripAfterCommit(ObjectId tripId);
}

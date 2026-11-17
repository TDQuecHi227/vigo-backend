package com.vigo_be.modules.interaction.service.contract;

import org.bson.types.ObjectId;

/**
 * A cung cấp thao tác tranh quyền ghi chung theo Trip.
 * B gọi sau khi mở transaction, trước khi kiểm tra lại quyền/item và ghi tương tác.
 * Đây phải là ghi có kiểm tra version trên DB, không phải synchronized trong JVM.
 * Implementation phải từ chối nếu Trip không tồn tại; không tạo Trip hoặc tự commit.
 */
public interface TripCollaborationGuard {

    void acquire(ObjectId tripId);
}

package com.vigo_be.modules.interaction.service.contract;

import org.bson.types.ObjectId;

/**
 * B đã hiện thực ở phase 5. Luồng membership gọi trong cùng transaction/guard.
 * Truyền membership ID cũ để không xóa nhầm Comment của một lần tham gia lại.
 * Handler chỉ đăng ký publish/đóng stream sau commit, không làm việc đó trước commit.
 */
public interface InteractionMembershipHandler {

    void memberRemoved(ObjectId tripId, ObjectId membershipId, ObjectId userId);

    void memberLeft(ObjectId tripId, ObjectId membershipId, ObjectId userId);

    void memberBecameViewer(ObjectId tripId, ObjectId membershipId, ObjectId userId);
}

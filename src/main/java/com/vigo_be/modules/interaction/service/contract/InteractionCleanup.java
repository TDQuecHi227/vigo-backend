package com.vigo_be.modules.interaction.service.contract;

import java.util.List;

import org.bson.types.ObjectId;

/** B đã hiện thực ở phase 5. Caller ghi phải giữ guard và transaction chung với xóa Trip/item. */
public interface InteractionCleanup {

    InteractionCleanupPreview previewForItems(ObjectId tripId, List<ObjectId> itemIds);

    void deleteForItems(ObjectId tripId, List<ObjectId> itemIds);

    void deleteForTrip(ObjectId tripId);
}

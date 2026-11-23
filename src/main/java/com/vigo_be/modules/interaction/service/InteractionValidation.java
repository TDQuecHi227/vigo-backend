package com.vigo_be.modules.interaction.service;

import com.vigo_be.modules.interaction.exception.InteractionException;
import org.bson.types.ObjectId;

public final class InteractionValidation {

    private InteractionValidation() {
    }

    public static ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw InteractionException.invalidInput(fieldName + " phải là ObjectId hợp lệ.");
        }

        return new ObjectId(value);
    }

    public static void requireExpectedVersion(Long expectedVersion) {
        if (expectedVersion == null || expectedVersion < 1) {
            throw InteractionException.invalidInput("expectedVersion phải là số nguyên từ 1 trở lên.");
        }
    }

    public static long requireStoredVersion(Long storedVersion) {
        if (storedVersion == null || storedVersion < 1) {
            throw InteractionException.dataNotReady();
        }

        return storedVersion;
    }

    public static void requireMatchingVersion(Long storedVersion, Long expectedVersion) {
        requireExpectedVersion(expectedVersion);
        long currentVersion = requireStoredVersion(storedVersion);

        if (currentVersion != expectedVersion.longValue()) {
            throw InteractionException.versionConflict();
        }
    }
}

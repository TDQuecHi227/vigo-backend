package com.vigo_be.modules.interaction.service;

import com.vigo_be.modules.interaction.exception.InteractionException;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InteractionValidationTest {

    @Test
    void parsesValidObjectIdAndRejectsInvalidValues() {
        ObjectId id = new ObjectId();
        assertEquals(id, InteractionValidation.parseId(id.toHexString(), "tripId"));
        assertThrows(InteractionException.class, () -> InteractionValidation.parseId(null, "tripId"));
        assertThrows(InteractionException.class, () -> InteractionValidation.parseId("bad-id", "tripId"));
    }

    @Test
    void requiresPositiveExpectedAndStoredVersions() {
        assertThrows(InteractionException.class, () -> InteractionValidation.requireExpectedVersion(null));
        assertThrows(InteractionException.class, () -> InteractionValidation.requireExpectedVersion(0L));
        assertThrows(InteractionException.class, () -> InteractionValidation.requireStoredVersion(null));
        assertThrows(InteractionException.class, () -> InteractionValidation.requireStoredVersion(0L));
        assertEquals(4L, InteractionValidation.requireStoredVersion(4L));
    }

    @Test
    void rejectsStaleVersionAndAcceptsCurrentVersion() {
        assertThrows(InteractionException.class, () -> InteractionValidation.requireMatchingVersion(3L, 2L));
        InteractionValidation.requireMatchingVersion(3L, 3L);
    }
}

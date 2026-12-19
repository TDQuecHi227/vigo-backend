package com.vigo_be.modules.place.service;

import com.vigo_be.infrastructure.integration.maps.GoongClient;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.place.repository.PlaceWriteRepository;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PlaceServiceTest {

    @Mock private GoongClient goong;
    @Mock private PlaceRepository places;
    @Mock private PlaceWriteRepository writes;
    @Mock private Validator validator;
    @InjectMocks private PlaceService service;

    @Test
    void rejectsBlankOrOverlongDestinationBeforeCallingGoong() {
        assertThrows(RuntimeException.class, () -> service.destinations("   "));
        assertThrows(RuntimeException.class, () -> service.destinations("x".repeat(201)));
        verifyNoInteractions(goong, places, writes);
    }

    @Test
    void rejectsInvalidExternalPlaceIdBeforeCallingGoong() {
        assertThrows(RuntimeException.class, () -> service.resolve("x"));
        assertThrows(RuntimeException.class, () -> service.resolve("x".repeat(2049)));
        verifyNoInteractions(goong, places, writes);
    }

    @Test
    void rejectsMalformedInternalPlaceIdBeforeDatabaseLookup() {
        assertThrows(RuntimeException.class, () -> service.getSelectedPlace("not-an-object-id"));
        verifyNoInteractions(goong, places, writes);
    }
}

package com.vigo_be.modules.photo.service;

import com.cloudinary.Cloudinary;
import com.vigo_be.infrastructure.integration.cloudinary.CloudinarySettings;
import com.vigo_be.modules.photo.repository.TripPhotoRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TripPhotoServiceTest {

    @Mock private Cloudinary cloudinary;
    @Mock private CloudinarySettings settings;
    @Mock private TripPhotoRepository photos;
    @Mock private TripRepository trips;
    @Mock private TripMemberRepository members;
    @InjectMocks private TripPhotoService service;

    @Test
    void rejectsInvalidIdentifiersBeforeLookingUpMembersOrCallingCloudinary() {
        assertThrows(RuntimeException.class,
                () -> service.listPhotos("bad-trip", "bad-item", "bad-user"));
        verifyNoInteractions(cloudinary, settings, photos, trips, members);
    }

    @Test
    void rejectsInvalidPhotoIdBeforeDatabaseLookup() {
        assertThrows(RuntimeException.class,
                () -> service.deletePhoto("64b000000000000000000001", "64b000000000000000000002",
                        "bad-photo", "64b000000000000000000003"));
        verifyNoInteractions(cloudinary, settings, photos, trips, members);
    }
}

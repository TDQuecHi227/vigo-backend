package com.vigo_be.modules.place.service;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place;
import com.vigo_be.modules.place.model.Place.PlaceProvider;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.place.repository.PlaceWriteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Nạp dữ liệu quán ăn địa phương chuẩn hóa (VIGO_CURATED) từ classpath JSON khi khởi động.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.seed.curated-places", havingValue = "true", matchIfMissing = true)
public class CuratedFoodSeeder implements ApplicationRunner {

    private final ObjectMapper objectMapper;
    private final PlaceRepository placeRepository;
    private final PlaceWriteRepository placeWriteRepository;

    @Override
    public void run(ApplicationArguments args) {
        try {
            ClassPathResource resource = new ClassPathResource("seed/curated-food-places.json");
            if (!resource.exists()) {
                return;
            }
            List<SeedPlaceItem> items;
            try (InputStream in = resource.getInputStream()) {
                items = objectMapper.readValue(in, new TypeReference<>() {});
            }
            Instant now = Instant.now();
            int seeded = 0;
            for (SeedPlaceItem entry : items) {
                if (entry.externalPlaceId() == null || entry.externalPlaceId().isBlank()) {
                    continue;
                }
                var existing = placeRepository.findByProviderAndExternalPlaceId(
                        PlaceProvider.VIGO_CURATED, entry.externalPlaceId());
                if (existing.isPresent() && existing.get().getDestinationKey() != null) {
                    continue;
                }
                Place place = new Place();
                place.setProvider(PlaceProvider.VIGO_CURATED);
                place.setExternalPlaceId(entry.externalPlaceId());
                place.setName(entry.name());
                place.setAddress(entry.address());
                place.setDescription(entry.description());
                place.setDestinationKey(entry.destinationKey());
                place.setLatitude(entry.latitude());
                place.setLongitude(entry.longitude());
                place.setRating(entry.rating());
                place.setPriceLevel(entry.priceLevel());
                place.setImageUrl(entry.imageUrl());
                place.setCategories(entry.categories());
                place.setMealSlots(entry.mealSlots());
                place.setSpecialties(entry.specialties());
                place.setIsCuratedLocal(true);
                place.setSourceAttribution("ViGo Curated Local");
                placeWriteRepository.resolve(place, now);
                seeded++;
            }
            if (seeded > 0) {
                log.info("Seeded {} VIGO_CURATED food places", seeded);
            }
        } catch (Exception ex) {
            log.warn("Skipped curated food seed: {} ({})", ex.getMessage(), ex.getClass().getSimpleName());
        }
    }

    public record SeedPlaceItem(
            String externalPlaceId,
            String name,
            String address,
            String description,
            String destinationKey,
            Double latitude,
            Double longitude,
            Double rating,
            Integer priceLevel,
            String imageUrl,
            List<String> categories,
            List<MealSlot> mealSlots,
            List<String> specialties) {
    }
}

package com.vigo_be.modules.itinerary.service;

import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodSuggestionScorerTest {

    private final FoodSuggestionScorer scorer = new FoodSuggestionScorer();

    @Test
    void infersMealSlotAtTimeBoundariesAndUsesLunchForInvalidInput() {
        assertEquals(MealSlot.BREAKFAST, scorer.inferMealSlot("05:00"));
        assertEquals(MealSlot.BREAKFAST, scorer.inferMealSlot("09:59"));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("10:00"));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("13:59"));
        assertEquals(MealSlot.SNACK, scorer.inferMealSlot("14:00"));
        assertEquals(MealSlot.SNACK, scorer.inferMealSlot("16:59"));
        assertEquals(MealSlot.DINNER, scorer.inferMealSlot("17:00"));
        assertEquals(MealSlot.DINNER, scorer.inferMealSlot("23:59"));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot(null));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("  "));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("24:00"));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("12:60"));
        assertEquals(MealSlot.LUNCH, scorer.inferMealSlot("noon"));
    }

    @Test
    void normalizesVietnameseDestinationNamesAndKnownAliases() {
        assertEquals("lam-dong", scorer.normalizeDestinationKey("  Du lịch Đà Lạt! "));
        assertEquals("khanh-hoa", scorer.normalizeDestinationKey("Nha Trang"));
        assertEquals("ha-noi", scorer.normalizeDestinationKey("Tỉnh Hà Nội"));
        assertEquals("unknown-town", scorer.normalizeDestinationKey("Unknown Town"));
        assertEquals("", scorer.normalizeDestinationKey(null));
        assertEquals("", scorer.normalizeDestinationKey("   "));
    }

    @Test
    void calculatesDistanceAndDistanceScoreForKnownCases() {
        assertEquals(0L, scorer.haversineMeters(10.0, 106.0, 10.0, 106.0));
        assertTrue(scorer.haversineMeters(10.0, 106.0, 10.01, 106.0) > 1_000);
        assertEquals(0.5, scorer.distanceScore(null, 5_000));
        assertEquals(1.0, scorer.distanceScore(0L, 5_000));
        assertEquals(0.15, scorer.distanceScore(1_000L, 1_000), 0.000001);
        assertTrue(scorer.distanceScore(10_000L, 5_000) < 0.15);
    }

    @Test
    void scoresMealSlotExactKeywordAdjacentAndUnmatchedPlaces() {
        Place place = new Place();
        place.setMealSlots(List.of(MealSlot.LUNCH));

        assertEquals(1.0, scorer.mealSlotScore(place, MealSlot.LUNCH, false));
        assertEquals(1.0, scorer.mealSlotScore(place, MealSlot.DINNER, true));
        assertEquals(0.5, scorer.mealSlotScore(place, MealSlot.DINNER, false));
        assertEquals(0.2, scorer.mealSlotScore(place, MealSlot.BREAKFAST, false));

        place.setMealSlots(null);
        assertEquals(0.2, scorer.mealSlotScore(place, MealSlot.LUNCH, false));
    }

    @Test
    void buildsScoreAndReasonsFromDistanceMealSlotAndPlaceDetails() {
        Place place = new Place();
        place.setMealSlots(List.of(MealSlot.LUNCH));
        place.setSpecialties(List.of("Bánh căn", "Lẩu gà", "Cà phê"));
        place.setRating(4.8);

        assertEquals(89.8, scorer.computeScore(1_000L, 5_000, place, MealSlot.LUNCH, false));
        List<String> reasons = scorer.buildMatchReasons(1_250L, "PREVIOUS_ITEM", MealSlot.LUNCH, place, false);

        assertEquals(4, reasons.size());
        assertTrue(reasons.get(0).contains("1,3 km"));
        assertTrue(reasons.get(1).contains("trưa"));
        assertTrue(reasons.get(2).contains("Bánh căn, Lẩu gà"));
        assertTrue(reasons.get(3).contains("4.8"));
    }
}

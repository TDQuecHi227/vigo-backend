package com.vigo_be.modules.itinerary.controller;

import com.vigo_be.modules.itinerary.dto.response.FoodSuggestionsResponse;
import com.vigo_be.modules.itinerary.dto.response.ItemDeletionPreviewResponse;
import com.vigo_be.modules.itinerary.dto.response.ItineraryResponse;
import com.vigo_be.modules.itinerary.dto.response.RouteResponse;
import com.vigo_be.modules.itinerary.service.FoodSuggestionService;
import com.vigo_be.modules.itinerary.service.ItineraryRouteService;
import com.vigo_be.modules.itinerary.service.ItineraryService;
import com.vigo_be.modules.place.model.MealSlot;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

import com.vigo_be.modules.itinerary.dto.request.CreateItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.MoveItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.ReorderItineraryItemsRequest;
import com.vigo_be.modules.itinerary.dto.request.UpdateItineraryItemRequest;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PatchMapping;

@RestController
@RequestMapping("/trips/{tripId}/itinerary")
@RequiredArgsConstructor
public class ItineraryController {

        private final ItineraryService itineraryService;
        private final ItineraryRouteService itineraryRouteService;
        private final FoodSuggestionService foodSuggestionService;

        @GetMapping
        public ItineraryResponse getItinerary(
                        @PathVariable String tripId,
                        Authentication authentication) {
                String currentUserId = authentication.getName();

                return itineraryService.getItinerary(
                                tripId,
                                currentUserId);
        }

        @GetMapping("/days/{dayNumber}/route")
        public RouteResponse getDayRoute(
                        @PathVariable String tripId,
                        @PathVariable int dayNumber,
                        @RequestParam(name = "vehicle", defaultValue = "car") String vehicle,
                        Authentication authentication) {
                return itineraryRouteService.getDayRoute(
                                tripId,
                                dayNumber,
                                vehicle,
                                authentication.getName());
        }

        @GetMapping("/items/{itemId}/food-suggestions")
        public FoodSuggestionsResponse getFoodSuggestions(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        @RequestParam(name = "mealSlot", required = false) MealSlot mealSlot,
                        @RequestParam(name = "limit", defaultValue = "8") int limit,
                        @RequestParam(name = "radiusMeters", defaultValue = "5000") int radiusMeters,
                        Authentication authentication) {
                return foodSuggestionService.getSuggestions(
                                tripId,
                                itemId,
                                mealSlot,
                                limit,
                                radiusMeters,
                                authentication.getName());
        }

        @PostMapping("/days/{dayId}/items")
        public ResponseEntity<ItineraryItemResponse> createItem(
                        @PathVariable String tripId,
                        @PathVariable String dayId,
                        Authentication authentication,
                        @Valid @RequestBody CreateItineraryItemRequest request) {
                ItineraryItemResponse response = itineraryService.createItem(
                                tripId,
                                dayId,
                                authentication.getName(),
                                request);

                return ResponseEntity
                                .status(HttpStatus.CREATED)
                                .body(response);
        }

        @PatchMapping("/items/{itemId}")
        public ItineraryItemResponse updateItem(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        Authentication authentication,
                        @Valid @RequestBody UpdateItineraryItemRequest request) {
                return itineraryService.updateItem(
                                tripId,
                                itemId,
                                authentication.getName(),
                                request);
        }

        @PatchMapping("/days/{dayId}/items/reorder")
        public List<ItineraryItemResponse> reorderItems(
                        @PathVariable String tripId,
                        @PathVariable String dayId,
                        Authentication authentication,
                        @Valid @RequestBody ReorderItineraryItemsRequest request) {
                return itineraryService.reorderItems(
                                tripId,
                                dayId,
                                authentication.getName(),
                                request);
        }

        @PatchMapping("/items/{itemId}/move")
        public ItineraryItemResponse moveItem(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        Authentication authentication,
                        @Valid @RequestBody MoveItineraryItemRequest request) {
                return itineraryService.moveItem(
                                tripId,
                                itemId,
                                authentication.getName(),
                                request);
        }

        @DeleteMapping("/items/{itemId}/place")
        public ItineraryItemResponse removePlace(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        @RequestParam(name = "expectedVersion", required = false) Long expectedVersion,
                        Authentication authentication) {
                return itineraryService.removePlace(
                                tripId,
                                itemId,
                                expectedVersion,
                                authentication.getName());
        }

        @PostMapping("/items/{itemId}/deletion-preview")
        public ItemDeletionPreviewResponse previewItemDeletion(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        Authentication authentication) {
                return itineraryService.previewItemDeletion(
                                tripId,
                                itemId,
                                authentication.getName());
        }

        @DeleteMapping("/items/{itemId}")
        public ResponseEntity<Void> deleteItem(
                        @PathVariable String tripId,
                        @PathVariable String itemId,
                        @RequestParam(name = "previewToken", required = false) String previewToken,
                        Authentication authentication) {
                itineraryService.deleteItem(
                                tripId,
                                itemId,
                                previewToken,
                                authentication.getName());
                return ResponseEntity.noContent().build();
        }
}

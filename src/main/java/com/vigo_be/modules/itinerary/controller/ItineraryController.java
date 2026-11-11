package com.vigo_be.modules.itinerary.controller;

import com.vigo_be.modules.itinerary.dto.response.ItineraryResponse;
import com.vigo_be.modules.itinerary.service.ItineraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.vigo_be.modules.itinerary.dto.request.CreateItineraryItemRequest;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.vigo_be.modules.itinerary.dto.request.UpdateItineraryItemRequest;
import org.springframework.web.bind.annotation.PatchMapping;
@RestController
@RequestMapping("/trips/{tripId}/itinerary")
@RequiredArgsConstructor
public class ItineraryController {

    private final ItineraryService itineraryService;

    @GetMapping
    public ItineraryResponse getItinerary(
            @PathVariable String tripId,
            Authentication authentication
    ) {
        String currentUserId = authentication.getName();

        return itineraryService.getItinerary(
                tripId,
                currentUserId
        );
    }
    @PostMapping("/days/{dayId}/items")
    public ResponseEntity<ItineraryItemResponse> createItem(
            @PathVariable String tripId,
            @PathVariable String dayId,
            Authentication authentication,
            @Valid @RequestBody CreateItineraryItemRequest request
    ) {
        ItineraryItemResponse response = itineraryService.createItem(
                tripId,
                dayId,
                authentication.getName(),
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
    @PatchMapping("/items/{itemId}")
    public ItineraryItemResponse updateItem(
            @PathVariable String tripId,
            @PathVariable String itemId,
            Authentication authentication,
            @Valid @RequestBody UpdateItineraryItemRequest request
    ) {
        return itineraryService.updateItem(
                tripId,
                itemId,
                authentication.getName(),
                request
        );
    }
}
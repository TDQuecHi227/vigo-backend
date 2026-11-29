package com.vigo_be.modules.trip.controller;

import java.net.URI;

import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
import com.vigo_be.modules.trip.dto.request.UpdateTripRequest;
import com.vigo_be.modules.trip.dto.request.TripDateRangePreviewRequest;
import com.vigo_be.modules.trip.dto.response.TripDateRangePreviewResponse;
import com.vigo_be.modules.trip.dto.request.ApplyTripDateRangeRequest;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.service.TripService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/trips")
@RequiredArgsConstructor
public class TripController {

    private final TripService tripService;

    @PostMapping
    public ResponseEntity<TripResponse> createTrip(Authentication authentication,
                                                  @Valid @RequestBody CreateTripRequest request) {
        TripResponse response = tripService.createTrip(TripAuthentication.currentUserId(authentication), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{tripId}").buildAndExpand(response.getId()).toUri();
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping
    public PagedModel<TripResponse> getTrips(Authentication authentication,
            @PageableDefault(size = 5, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(tripService.getTrips(TripAuthentication.currentUserId(authentication), pageable));
    }

    @GetMapping("/{tripId}")
    public TripResponse getTripById(@PathVariable String tripId, Authentication authentication) {
        return tripService.getTripById(tripId, TripAuthentication.currentUserId(authentication));
    }

    @PatchMapping("/{tripId}")
    public TripResponse updateTrip(@PathVariable String tripId, Authentication authentication,
                                   @Valid @RequestBody UpdateTripRequest request) {
        return tripService.updateTrip(tripId, TripAuthentication.currentUserId(authentication), request);
    }

    @DeleteMapping("/{tripId}")
    public ResponseEntity<String> deleteTrip(@PathVariable String tripId, Authentication authentication) {
        tripService.deleteTrip(tripId, TripAuthentication.currentUserId(authentication));
        return ResponseEntity.ok("Đã xóa chuyến đi thành công");
    }

    @PostMapping("/{tripId}/date-range/preview")
    public TripDateRangePreviewResponse previewDateRange(
            @PathVariable String tripId,
            Authentication authentication,
            @Valid @RequestBody TripDateRangePreviewRequest request
    ) {
        return tripService.previewDateRange(
                tripId,
                TripAuthentication.currentUserId(authentication),
                request
        );
    }

    @PatchMapping("/{tripId}/date-range")
    public TripResponse applyDateRange(
            @PathVariable String tripId,
            Authentication authentication,
            @Valid @RequestBody ApplyTripDateRangeRequest request
    ) {
        return tripService.applyDateRange(
                tripId,
                TripAuthentication.currentUserId(authentication),
                request
        );
    }
}

package com.vigo_be.modules.template.controller;

import java.math.BigDecimal;

import com.vigo_be.modules.template.dto.request.CreateTripFromTemplateRequest;
import com.vigo_be.modules.template.dto.response.ItineraryTemplateResponse;
import com.vigo_be.modules.template.service.ItineraryTemplateService;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/itinerary-templates")
@RequiredArgsConstructor
public class ItineraryTemplateController {

    private final ItineraryTemplateService templates;

    @GetMapping
    public PagedModel<ItineraryTemplateResponse> search(
            @RequestParam(required = false) String destination,
            @RequestParam(required = false) Integer minDays,
            @RequestParam(required = false) Integer maxDays,
            @RequestParam(required = false) BigDecimal minBudget,
            @RequestParam(required = false) BigDecimal maxBudget,
            @RequestParam(required = false) String activity,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return new PagedModel<>(templates.searchPublished(
                destination, minDays, maxDays, minBudget, maxBudget, activity, tag, page, size));
    }

    @GetMapping("/recommended")
    public java.util.List<ItineraryTemplateResponse> recommend(
            @RequestParam(required = false) String destination,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) BigDecimal budget,
            @RequestParam(defaultValue = "10") int size
    ) {
        return templates.recommend(destination, days, budget, size);
    }

    @GetMapping("/{templateId}")
    public ItineraryTemplateResponse get(@PathVariable String templateId) {
        return templates.getPublished(templateId);
    }

    @PostMapping("/{templateId}/trips")
    public ResponseEntity<TripResponse> copyToTrip(
            @PathVariable String templateId,
            Authentication authentication,
            @Valid @RequestBody CreateTripFromTemplateRequest request
    ) {
        TripResponse response = templates.copyToTrip(templateId, authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path("/trips/{tripId}").buildAndExpand(response.getId()).toUri())
                .body(response);
    }
}

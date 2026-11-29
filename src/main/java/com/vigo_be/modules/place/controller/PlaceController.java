package com.vigo_be.modules.place.controller;

import com.vigo_be.modules.place.dto.response.PlaceSearchResponse;
import com.vigo_be.modules.place.dto.response.PlaceDestinationsResponse;
import com.vigo_be.modules.place.dto.response.ResolvedPlaceResponse;
import com.vigo_be.modules.place.dto.request.PlaceSearchRequest;
import com.vigo_be.modules.place.dto.request.ResolvePlaceRequest;
import com.vigo_be.modules.place.service.PlaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@RestController
@RequestMapping("/places")
@RequiredArgsConstructor
public class PlaceController {

    private final PlaceService placeService;

    @GetMapping("/destinations")
    public PlaceDestinationsResponse destinations(@RequestParam(name = "q", defaultValue = "") String query) {
        return placeService.destinations(query);
    }

    @GetMapping("/search")
    public PlaceSearchResponse search(@Valid @ModelAttribute PlaceSearchRequest request) {
        return placeService.search(request);
    }

    @PostMapping("/resolve")
    public ResolvedPlaceResponse resolve(@Valid @RequestBody ResolvePlaceRequest request) {
        return placeService.resolve(request.externalPlaceId());
    }

    @GetMapping("/{placeId}")
    public ResolvedPlaceResponse getSelectedPlace(@PathVariable String placeId) {
        return placeService.getSelectedPlace(placeId);
    }
}

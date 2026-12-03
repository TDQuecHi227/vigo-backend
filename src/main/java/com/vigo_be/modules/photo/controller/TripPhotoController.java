package com.vigo_be.modules.photo.controller;

import com.vigo_be.modules.photo.dto.TripPhotoResponse;
import com.vigo_be.modules.photo.service.TripPhotoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/trips/{tripId}/itinerary/items/{itemId}/photos")
@RequiredArgsConstructor
public class TripPhotoController {
    private final TripPhotoService tripPhotos;

    @GetMapping
    public List<TripPhotoResponse> listPhotos(
            @PathVariable String tripId,
            @PathVariable String itemId,
            Authentication authentication) {
        return tripPhotos.listPhotos(tripId, itemId, authentication.getName());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TripPhotoResponse> uploadPhoto(
            @PathVariable String tripId,
            @PathVariable String itemId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "caption", required = false) String caption,
            Authentication authentication) {
        TripPhotoResponse response = tripPhotos.uploadPhoto(
                tripId, itemId, authentication.getName(), file, caption);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{photoId}")
    public ResponseEntity<Void> deletePhoto(
            @PathVariable String tripId,
            @PathVariable String itemId,
            @PathVariable String photoId,
            Authentication authentication) {
        tripPhotos.deletePhoto(tripId, itemId, photoId, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}

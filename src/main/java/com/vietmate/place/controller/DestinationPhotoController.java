package com.vietmate.place.controller;

import com.vietmate.place.service.DestinationPhotoService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Cover photo of a destination for trip cards and trip headers (UI round 4, Bắc 25/11): replaces the plain
 * gradient when a photo is found. 404 keeps the gradient that the card already has underneath.
 */
@RestController
public class DestinationPhotoController {

    private final DestinationPhotoService photos;

    public DestinationPhotoController(DestinationPhotoService photos) {
        this.photos = photos;
    }

    @GetMapping("/destination-photos")
    public ResponseEntity<byte[]> photo(@RequestParam(value = "name", required = false) String name) {
        return photos.photo(name)
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.maxAge(Duration.ofHours(6))).build());
    }
}

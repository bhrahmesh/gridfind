package com.grydfynd.venue.controller;

import com.grydfynd.venue.dto.AmenityResponse;
import com.grydfynd.venue.dto.SportResponse;
import com.grydfynd.venue.service.CatalogService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/sports")
    public ResponseEntity<List<SportResponse>> getAllSports() {
        return ResponseEntity.ok(catalogService.getAllSports());
    }

    @GetMapping("/amenities")
    public ResponseEntity<List<AmenityResponse>> getAllAmenities() {
        return ResponseEntity.ok(catalogService.getAllAmenities());
    }
}

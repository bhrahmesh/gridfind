package com.grydfynd.venue.service;

import com.grydfynd.venue.dto.AmenityResponse;
import com.grydfynd.venue.dto.SportResponse;
import com.grydfynd.venue.entity.Amenity;
import com.grydfynd.venue.entity.Sport;
import com.grydfynd.venue.repository.AmenityRepository;
import com.grydfynd.venue.repository.SportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class CatalogService {

    private final SportRepository sportRepository;
    private final AmenityRepository amenityRepository;

    public CatalogService(SportRepository sportRepository, AmenityRepository amenityRepository) {
        this.sportRepository = sportRepository;
        this.amenityRepository = amenityRepository;
    }

    @Transactional(readOnly = true)
    public List<SportResponse> getAllSports() {
        return sportRepository.findAllByActiveTrueOrderBySortOrderAsc()
                .stream()
                .map(this::mapToSportResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AmenityResponse> getAllAmenities() {
        return amenityRepository.findAllByActiveTrueOrderBySortOrderAsc()
                .stream()
                .map(this::mapToAmenityResponse)
                .collect(Collectors.toList());
    }

    public SportResponse mapToSportResponse(Sport s) {
        return new SportResponse(s.getId(), s.getName(), s.getCode(), s.getIcon(), s.getSortOrder());
    }

    public AmenityResponse mapToAmenityResponse(Amenity a) {
        return new AmenityResponse(a.getId(), a.getName(), a.getCode(), a.getIcon(), a.getSortOrder());
    }
}

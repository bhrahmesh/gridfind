package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.Amenity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AmenityRepository extends JpaRepository<Amenity, UUID> {
    List<Amenity> findAllByActiveTrueOrderBySortOrderAsc();
    Optional<Amenity> findByCodeIgnoreCase(String code);
}

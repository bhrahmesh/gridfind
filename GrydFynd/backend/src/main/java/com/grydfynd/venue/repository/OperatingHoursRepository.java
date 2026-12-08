package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.OperatingHours;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OperatingHoursRepository extends JpaRepository<OperatingHours, UUID> {

    @Query("SELECT oh FROM OperatingHours oh WHERE oh.venue.id = :venueId AND oh.ground IS NULL ORDER BY oh.dayOfWeek ASC, oh.openTime ASC")
    List<OperatingHours> findAllByVenueId(UUID venueId);

    @Query("SELECT oh FROM OperatingHours oh WHERE oh.ground.id = :groundId ORDER BY oh.dayOfWeek ASC, oh.openTime ASC")
    List<OperatingHours> findAllByGroundId(UUID groundId);

    @Query("SELECT oh FROM OperatingHours oh WHERE oh.venue.id IN :venueIds ORDER BY oh.dayOfWeek ASC, oh.openTime ASC")
    List<OperatingHours> findAllByVenueIdIn(List<UUID> venueIds);

    @Query("SELECT oh FROM OperatingHours oh WHERE oh.venue.id = :venueId ORDER BY oh.dayOfWeek ASC, oh.openTime ASC")
    List<OperatingHours> findAllByVenueIdIncludingGrounds(UUID venueId);

    void deleteAllByVenueIdAndGroundIsNull(UUID venueId);

    void deleteAllByGroundId(UUID groundId);
}

package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.Sport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SportRepository extends JpaRepository<Sport, UUID> {
    List<Sport> findAllByActiveTrueOrderBySortOrderAsc();
    Optional<Sport> findByCodeIgnoreCase(String code);
}

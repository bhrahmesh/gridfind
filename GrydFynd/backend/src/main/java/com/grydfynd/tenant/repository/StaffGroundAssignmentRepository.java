package com.grydfynd.tenant.repository;

import com.grydfynd.tenant.entity.StaffGroundAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface StaffGroundAssignmentRepository extends JpaRepository<StaffGroundAssignment, UUID> {

    @Query("SELECT a.ground.id FROM StaffGroundAssignment a WHERE a.membership.id = :membershipId")
    List<UUID> findAssignedGroundIdsByMembershipId(@Param("membershipId") UUID membershipId);

    void deleteAllByMembershipId(UUID membershipId);
}

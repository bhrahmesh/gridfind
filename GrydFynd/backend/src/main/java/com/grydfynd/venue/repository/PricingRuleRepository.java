package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.PricingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PricingRuleRepository extends JpaRepository<PricingRule, UUID> {

    @Query("SELECT pr FROM PricingRule pr LEFT JOIN FETCH pr.sport WHERE pr.ground.id = :groundId ORDER BY pr.priority DESC, pr.createdAt ASC")
    List<PricingRule> findAllByGroundId(UUID groundId);

    @Query("SELECT pr FROM PricingRule pr WHERE pr.ground.id = :groundId AND pr.active = true")
    List<PricingRule> findAllActiveByGroundId(UUID groundId);

    @Query("SELECT pr FROM PricingRule pr WHERE pr.ground.id IN :groundIds AND pr.active = true")
    List<PricingRule> findAllActiveByGroundIdIn(List<UUID> groundIds);
}

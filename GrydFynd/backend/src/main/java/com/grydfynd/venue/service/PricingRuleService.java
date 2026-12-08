package com.grydfynd.venue.service;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.venue.dto.PricingRuleRequest;
import com.grydfynd.venue.dto.PricingRuleResponse;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.PricingRule;
import com.grydfynd.venue.entity.Sport;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.repository.GroundRepository;
import com.grydfynd.venue.repository.PricingRuleRepository;
import com.grydfynd.venue.repository.SportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PricingRuleService {

    private final PricingRuleRepository pricingRuleRepository;
    private final GroundRepository groundRepository;
    private final SportRepository sportRepository;
    private final VenueService venueService;

    public PricingRuleService(PricingRuleRepository pricingRuleRepository,
                              GroundRepository groundRepository,
                              SportRepository sportRepository,
                              VenueService venueService) {
        this.pricingRuleRepository = pricingRuleRepository;
        this.groundRepository = groundRepository;
        this.sportRepository = sportRepository;
        this.venueService = venueService;
    }

    @Transactional
    public PricingRuleResponse createPricingRule(UUID userId, UUID groundId, PricingRuleRequest request) {
        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found"));

        venueService.verifyTenantAccess(userId, ground.getTenant().getId(), true);

        if (request.getPricePaise() <= 0) {
            throw new IllegalArgumentException("Price must be strictly positive (greater than 0 paise).");
        }

        if (request.getStartTime() == null || request.getEndTime() == null) {
            throw new IllegalArgumentException("Start time and end time are required.");
        }

        if (!request.getStartTime().isBefore(request.getEndTime())) {
            throw new IllegalArgumentException("Start time must be strictly before end time.");
        }

        if (request.getDayOfWeek() != null && (request.getDayOfWeek() < 1 || request.getDayOfWeek() > 7)) {
            throw new IllegalArgumentException("Day of week must be between 1 and 7, or null for all days.");
        }

        Sport sport = null;
        if (request.getSportId() != null) {
            sport = sportRepository.findById(request.getSportId())
                    .orElseThrow(() -> new ResourceNotFoundException("Sport not found"));
        }

        // Ambiguous overlapping rule check:
        // Check active rules for the same ground.
        // If an active rule covers the same day (or one applies to all days)
        // AND time intervals overlap [start, end)
        // AND both have identical priority -> reject as ambiguous conflict.
        List<PricingRule> activeRules = pricingRuleRepository.findAllActiveByGroundId(groundId);
        for (PricingRule existing : activeRules) {
            boolean dayOverlaps = (request.getDayOfWeek() == null || existing.getDayOfWeek() == null
                    || request.getDayOfWeek().equals(existing.getDayOfWeek()));

            if (dayOverlaps) {
                boolean timeOverlaps = request.getStartTime().isBefore(existing.getEndTime())
                        && existing.getStartTime().isBefore(request.getEndTime());

                if (timeOverlaps && existing.getPriority() == request.getPriority()) {
                    throw new IllegalArgumentException(
                            "Ambiguous pricing rule conflict: Rule '" + existing.getRuleName() +
                            "' already covers overlapping time window with identical priority " + existing.getPriority() +
                            ". Please adjust priority or time window."
                    );
                }
            }
        }

        PricingRule rule = new PricingRule(
                ground,
                sport,
                request.getRuleName().trim(),
                request.getRuleType() != null ? request.getRuleType() : PricingRuleType.REGULAR,
                request.getDayOfWeek(),
                request.getStartTime(),
                request.getEndTime(),
                request.getPricePaise(),
                request.getPriority()
        );

        PricingRule saved = pricingRuleRepository.save(rule);
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<PricingRuleResponse> listPricingRules(UUID userId, UUID groundId) {
        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found"));

        venueService.verifyTenantAccess(userId, ground.getTenant().getId(), false);

        return pricingRuleRepository.findAllByGroundId(groundId)
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public PricingRuleResponse deactivatePricingRule(UUID userId, UUID ruleId) {
        PricingRule rule = pricingRuleRepository.findById(ruleId)
                .orElseThrow(() -> new ResourceNotFoundException("Pricing rule not found"));

        venueService.verifyTenantAccess(userId, rule.getGround().getTenant().getId(), true);

        rule.setActive(false);
        rule.setUpdatedAt(Instant.now());
        PricingRule saved = pricingRuleRepository.save(rule);
        return mapToResponse(saved);
    }

    public PricingRuleResponse mapToResponse(PricingRule rule) {
        PricingRuleResponse dto = new PricingRuleResponse();
        dto.setId(rule.getId());
        dto.setGroundId(rule.getGround().getId());
        if (rule.getSport() != null) {
            dto.setSportId(rule.getSport().getId());
            dto.setSportName(rule.getSport().getName());
        }
        dto.setRuleName(rule.getRuleName());
        dto.setRuleType(rule.getRuleType());
        dto.setDayOfWeek(rule.getDayOfWeek());
        if (rule.getDayOfWeek() != null) {
            dto.setDayName(DayOfWeek.of(rule.getDayOfWeek()).getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        } else {
            dto.setDayName("All Days");
        }
        dto.setStartTime(rule.getStartTime());
        dto.setEndTime(rule.getEndTime());
        dto.setPricePaise(rule.getPricePaise());
        dto.setPriority(rule.getPriority());
        dto.setActive(rule.isActive());
        dto.setCreatedAt(rule.getCreatedAt());
        return dto;
    }
}

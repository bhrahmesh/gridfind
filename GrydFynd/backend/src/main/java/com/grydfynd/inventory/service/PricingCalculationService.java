package com.grydfynd.inventory.service;

import com.grydfynd.venue.entity.PricingRule;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Selects the best-matching pricing rule for a given slot.
 *
 * <p>Algorithm (deterministic):
 * <ol>
 *   <li>Keep only active rules whose time window covers the slot's start time.</li>
 *   <li>Among those, prefer rules whose dayOfWeek matches the slot day over wildcard (null) rules.</li>
 *   <li>Sort by priority DESC — the highest priority wins.</li>
 * </ol>
 */
@Service
public class PricingCalculationService {

    /**
     * Returns the price in paise for the given slot start, or empty if no matching rule found.
     *
     * @param rules      All active pricing rules for the ground (pre-fetched, ordered by priority DESC)
     * @param slotStart  The slot's start time in the venue's timezone
     */
    public Optional<Integer> calculatePrice(List<PricingRule> rules, ZonedDateTime slotStart) {
        return findMatchingRule(rules, slotStart).map(PricingRule::getPricePaise);
    }

    /**
     * Returns the deterministic highest-priority active PricingRule matching the given slot start.
     */
    public Optional<PricingRule> findMatchingRule(List<PricingRule> rules, ZonedDateTime slotStart) {
        if (rules == null || rules.isEmpty()) {
            return Optional.empty();
        }

        int slotDow = slotStart.getDayOfWeek().getValue(); // 1=Mon..7=Sun
        java.time.LocalTime slotTime = slotStart.toLocalTime();

        return rules.stream()
            .filter(PricingRule::isActive)
            // Rule must cover the slot's start time: startTime <= slotTime < endTime
            .filter(rule -> !slotTime.isBefore(rule.getStartTime()) && slotTime.isBefore(rule.getEndTime()))
            // Rule must match the day: specific day wins over wildcard, same priority = specific day preferred
            .filter(rule -> rule.getDayOfWeek() == null || rule.getDayOfWeek() == slotDow)
            // Sort: higher priority first; for equal priority, day-specific before wildcard
            .sorted(Comparator
                .comparingInt(PricingRule::getPriority).reversed()
                .thenComparingInt((PricingRule r) -> r.getDayOfWeek() != null ? 0 : 1))
            .findFirst();
    }
}

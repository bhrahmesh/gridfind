package com.grydfynd.pos.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class BookingPriceQuoteResponse {

    private UUID groundId;
    private String groundName;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private Instant startTime;
    private Instant endTime;
    private long durationMinutes;
    private List<RuleBreakdownItem> ruleBreakdown;
    private int totalPricePaise;
    private String currency;
    private boolean available;
    private String unavailableReason;
    private boolean inProgressWalkInEligible;
    private Instant quotedAt;

    public static class RuleBreakdownItem {
        private UUID pricingRuleId;
        private String ruleName;
        private String ruleType;
        private int amountPaise;

        public RuleBreakdownItem() {}
        public RuleBreakdownItem(UUID pricingRuleId, String ruleName, String ruleType, int amountPaise) {
            this.pricingRuleId = pricingRuleId;
            this.ruleName = ruleName;
            this.ruleType = ruleType;
            this.amountPaise = amountPaise;
        }

        public UUID getPricingRuleId() { return pricingRuleId; }
        public void setPricingRuleId(UUID pricingRuleId) { this.pricingRuleId = pricingRuleId; }
        public String getRuleName() { return ruleName; }
        public void setRuleName(String ruleName) { this.ruleName = ruleName; }
        public String getRuleType() { return ruleType; }
        public void setRuleType(String ruleType) { this.ruleType = ruleType; }
        public int getAmountPaise() { return amountPaise; }
        public void setAmountPaise(int amountPaise) { this.amountPaise = amountPaise; }
    }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }
    public String getGroundName() { return groundName; }
    public void setGroundName(String groundName) { this.groundName = groundName; }
    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }
    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }
    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }
    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }
    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }
    public long getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(long durationMinutes) { this.durationMinutes = durationMinutes; }
    public List<RuleBreakdownItem> getRuleBreakdown() { return ruleBreakdown; }
    public void setRuleBreakdown(List<RuleBreakdownItem> ruleBreakdown) { this.ruleBreakdown = ruleBreakdown; }
    public int getTotalPricePaise() { return totalPricePaise; }
    public void setTotalPricePaise(int totalPricePaise) { this.totalPricePaise = totalPricePaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public String getUnavailableReason() { return unavailableReason; }
    public void setUnavailableReason(String unavailableReason) { this.unavailableReason = unavailableReason; }
    public boolean isInProgressWalkInEligible() { return inProgressWalkInEligible; }
    public void setInProgressWalkInEligible(boolean inProgressWalkInEligible) { this.inProgressWalkInEligible = inProgressWalkInEligible; }
    public Instant getQuotedAt() { return quotedAt; }
    public void setQuotedAt(Instant quotedAt) { this.quotedAt = quotedAt; }
}

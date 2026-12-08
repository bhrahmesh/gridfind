package com.grydfynd.venue.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.grydfynd.venue.enums.PricingRuleType;
import jakarta.validation.constraints.*;
import java.time.LocalTime;
import java.util.UUID;

public class PricingRuleRequest {

    @NotBlank(message = "Rule name is required")
    @Size(max = 100, message = "Rule name cannot exceed 100 characters")
    private String ruleName;

    private PricingRuleType ruleType = PricingRuleType.REGULAR;

    private UUID sportId;

    @Min(value = 1, message = "Day of week must be between 1 and 7")
    @Max(value = 7, message = "Day of week must be between 1 and 7")
    private Short dayOfWeek; // null = applies to all days

    @NotNull(message = "Start time is required")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;

    @NotNull(message = "End time is required")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;

    @Min(value = 100, message = "Price must be at least 100 paise (Rs 1.00)")
    private int pricePaise;

    private int priority = 0;

    public PricingRuleRequest() {}

    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }

    public PricingRuleType getRuleType() { return ruleType; }
    public void setRuleType(PricingRuleType ruleType) { this.ruleType = ruleType; }

    public UUID getSportId() { return sportId; }
    public void setSportId(UUID sportId) { this.sportId = sportId; }

    public Short getDayOfWeek() { return dayOfWeek; }
    public void setDayOfWeek(Short dayOfWeek) { this.dayOfWeek = dayOfWeek; }

    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }

    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }

    public int getPricePaise() { return pricePaise; }
    public void setPricePaise(int pricePaise) { this.pricePaise = pricePaise; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
}

package com.grydfynd.venue.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.grydfynd.venue.enums.PricingRuleType;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

public class PricingRuleResponse {

    private UUID id;
    private UUID groundId;
    private UUID sportId;
    private String sportName;
    private String ruleName;
    private PricingRuleType ruleType;
    private Short dayOfWeek;
    private String dayName;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;

    private int pricePaise;
    private double priceRupees;
    private int priority;
    private boolean active;
    private Instant createdAt;

    public PricingRuleResponse() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }

    public UUID getSportId() { return sportId; }
    public void setSportId(UUID sportId) { this.sportId = sportId; }

    public String getSportName() { return sportName; }
    public void setSportName(String sportName) { this.sportName = sportName; }

    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }

    public PricingRuleType getRuleType() { return ruleType; }
    public void setRuleType(PricingRuleType ruleType) { this.ruleType = ruleType; }

    public Short getDayOfWeek() { return dayOfWeek; }
    public void setDayOfWeek(Short dayOfWeek) { this.dayOfWeek = dayOfWeek; }

    public String getDayName() { return dayName; }
    public void setDayName(String dayName) { this.dayName = dayName; }

    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }

    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }

    public int getPricePaise() { return pricePaise; }
    public void setPricePaise(int pricePaise) {
        this.pricePaise = pricePaise;
        this.priceRupees = pricePaise / 100.0;
    }

    public double getPriceRupees() { return priceRupees; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}

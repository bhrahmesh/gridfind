package com.grydfynd.inventory.dto;

import com.grydfynd.inventory.enums.SlotStatus;
import java.time.Instant;

public class SlotDto {

    private Instant startTime;
    private Instant endTime;
    private SlotStatus status;
    /** Price in integer paise (1 INR = 100 paise). Null when status is not AVAILABLE/UNPRICED. */
    private Integer pricePaise;
    /** Convenience rupees string, e.g. "₹800". Null when pricePaise is null. */
    private String priceDisplay;
    private String currency = "INR";

    public SlotDto() {}

    public SlotDto(Instant startTime, Instant endTime, SlotStatus status, Integer pricePaise) {
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = status;
        this.pricePaise = pricePaise;
        this.priceDisplay = pricePaise != null
            ? "₹" + (pricePaise / 100)
            : null;
    }

    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }

    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }

    public SlotStatus getStatus() { return status; }
    public void setStatus(SlotStatus status) { this.status = status; }

    public Integer getPricePaise() { return pricePaise; }
    public void setPricePaise(Integer pricePaise) { this.pricePaise = pricePaise; }

    public String getPriceDisplay() { return priceDisplay; }
    public void setPriceDisplay(String priceDisplay) { this.priceDisplay = priceDisplay; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}

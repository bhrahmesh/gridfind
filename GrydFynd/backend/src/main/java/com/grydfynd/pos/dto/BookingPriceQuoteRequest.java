package com.grydfynd.pos.dto;

import com.grydfynd.booking.enums.BookingSource;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

public class BookingPriceQuoteRequest {

    @NotNull(message = "groundId is required")
    private UUID groundId;

    @NotNull(message = "startTime is required")
    private Instant startTime;

    @NotNull(message = "endTime is required")
    private Instant endTime;

    private BookingSource source = BookingSource.WALK_IN;

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }
    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }
    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }
    public BookingSource getSource() { return source; }
    public void setSource(BookingSource source) { this.source = source; }
}

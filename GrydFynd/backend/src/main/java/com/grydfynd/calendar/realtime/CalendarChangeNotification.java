package com.grydfynd.calendar.realtime;

import java.time.Instant;
import java.util.UUID;

/**
 * Minimal STOMP invalidation payload broadcast to authorized venue calendar subscribers.
 * Clients treat this as an invalidation signal to refresh authoritative REST data.
 */
public record CalendarChangeNotification(
        int schemaVersion,
        UUID eventId,
        CalendarChangeType type,
        UUID tenantId,
        UUID venueId,
        UUID groundId,
        UUID reservationId,
        Instant affectedFrom,
        Instant affectedTo,
        Instant previousFrom,
        Instant previousTo,
        boolean fullVenueInvalidation,
        Instant occurredAt
) {
    public static CalendarChangeNotification fromEvent(CalendarChangedEvent event) {
        return new CalendarChangeNotification(
                1,
                event.eventId(),
                event.type(),
                event.tenantId(),
                event.venueId(),
                event.groundId(),
                event.reservationId(),
                event.affectedFrom(),
                event.affectedTo(),
                event.previousFrom(),
                event.previousTo(),
                event.fullVenueInvalidation(),
                event.occurredAt()
        );
    }
}

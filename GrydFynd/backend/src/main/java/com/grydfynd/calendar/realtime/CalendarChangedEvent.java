package com.grydfynd.calendar.realtime;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable internal Spring domain event emitted inside authoritative @Transactional mutations.
 * Contains no JPA entities and no customer PII.
 */
public record CalendarChangedEvent(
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

    public static CalendarChangedEvent forReservation(
            CalendarChangeType type,
            UUID tenantId,
            UUID venueId,
            UUID groundId,
            UUID reservationId,
            Instant affectedFrom,
            Instant affectedTo) {
        return new CalendarChangedEvent(
                UUID.randomUUID(),
                type,
                tenantId,
                venueId,
                groundId,
                reservationId,
                affectedFrom,
                affectedTo,
                null,
                null,
                false,
                Instant.now()
        );
    }

    public static CalendarChangedEvent forReservationIntervalUpdate(
            CalendarChangeType type,
            UUID tenantId,
            UUID venueId,
            UUID groundId,
            UUID reservationId,
            Instant affectedFrom,
            Instant affectedTo,
            Instant previousFrom,
            Instant previousTo) {
        return new CalendarChangedEvent(
                UUID.randomUUID(),
                type,
                tenantId,
                venueId,
                groundId,
                reservationId,
                affectedFrom,
                affectedTo,
                previousFrom,
                previousTo,
                false,
                Instant.now()
        );
    }

    public static CalendarChangedEvent forVenueConfig(
            UUID tenantId,
            UUID venueId,
            UUID groundId) {
        return new CalendarChangedEvent(
                UUID.randomUUID(),
                CalendarChangeType.VENUE_CONFIG_UPDATED,
                tenantId,
                venueId,
                groundId,
                null,
                null,
                null,
                null,
                null,
                true,
                Instant.now()
        );
    }
}

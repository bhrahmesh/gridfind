package com.grydfynd.calendar.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CalendarQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public CalendarQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record CalendarReservationRow(
            UUID reservationId,
            UUID groundId,
            String groundName,
            UUID sportId,
            String sportName,
            String sportCode,
            Instant startTime,
            Instant endTime,
            String reservationStatus,
            String reservationType,
            Instant expiresAt,
            Instant createdAt,
            UUID bookingId,
            String bookingReference,
            String bookingSource,
            Integer priceSnapshotPaise,
            String currency,
            Integer collectedPaise,
            String maintenanceReason
    ) {}

    public record CalendarEventDetailRow(
            UUID reservationId,
            UUID tenantId,
            UUID venueId,
            String venueName,
            String venueTimezone,
            UUID groundId,
            String groundName,
            String sportName,
            String sportCode,
            Instant startTime,
            Instant endTime,
            String reservationStatus,
            String reservationType,
            Instant expiresAt,
            String reservationNotes,
            Instant createdAt,
            Instant updatedAt,
            UUID bookingId,
            String bookingReference,
            String bookingSource,
            Integer priceSnapshotPaise,
            Integer collectedPaise,
            String currency,
            Instant confirmedAt,
            Instant cancelledAt,
            String cancellationReason,
            boolean guestCustomer,
            String customerName,
            String customerPhone,
            String customerEmail,
            String externalPlatformName,
            String externalBookingReference,
            String maintenanceReason,
            String maintenanceNotes,
            Instant releasedAt,
            String releaseReason,
            String createdByName
    ) {}

    public List<CalendarReservationRow> findReservationsInRange(
            UUID tenantId,
            List<UUID> groundIds,
            Instant rangeStart,
            Instant rangeEnd,
            List<UUID> sportIds,
            List<String> statuses,
            List<String> sources) {

        if (groundIds == null || groundIds.isEmpty()) {
            return List.of();
        }

        StringBuilder sql = new StringBuilder("""
            SELECT
                r.id                   AS reservation_id,
                r.ground_id            AS ground_id,
                g.name                 AS ground_name,
                s.id                   AS sport_id,
                s.name                 AS sport_name,
                s.code                 AS sport_code,
                r.start_time           AS start_time,
                r.end_time             AS end_time,
                r.reservation_status   AS reservation_status,
                r.reservation_type     AS reservation_type,
                r.expires_at           AS expires_at,
                r.created_at           AS created_at,
                bd.id                  AS booking_id,
                bd.booking_reference   AS booking_reference,
                bd.booking_source      AS booking_source,
                bd.price_snapshot_paise AS price_snapshot_paise,
                bd.currency            AS currency,
                CASE WHEN bd.id IS NOT NULL THEN COALESCE((
                    SELECT SUM(pr.amount_paise)
                    FROM payment_records pr
                    WHERE pr.booking_id = bd.id
                      AND pr.payment_record_status = 'RECORDED'
                ), 0) ELSE NULL END    AS collected_paise,
                md.reason              AS maintenance_reason
            FROM inventory_reservations r
            JOIN grounds g ON g.id = r.ground_id AND g.deleted_at IS NULL
            JOIN sports s ON s.id = g.sport_id
            LEFT JOIN booking_details bd ON bd.reservation_id = r.id
            LEFT JOIN maintenance_details md ON md.reservation_id = r.id
            WHERE r.tenant_id = :tenantId
              AND r.ground_id IN (:groundIds)
              AND r.start_time < :rangeEnd
              AND r.end_time   > :rangeStart
            """);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", tenantId)
                .addValue("groundIds", groundIds)
                .addValue("rangeStart", Timestamp.from(rangeStart), Types.TIMESTAMP)
                .addValue("rangeEnd", Timestamp.from(rangeEnd), Types.TIMESTAMP);

        if (sportIds != null && !sportIds.isEmpty()) {
            sql.append("  AND g.sport_id IN (:sportIds)\n");
            params.addValue("sportIds", sportIds);
        }
        if (statuses != null && !statuses.isEmpty()) {
            sql.append("  AND r.reservation_status IN (:statuses)\n");
            params.addValue("statuses", statuses);
        }
        if (sources != null && !sources.isEmpty()) {
            sql.append("""
                  AND COALESCE(
                        bd.booking_source,
                        CASE WHEN r.reservation_type IN ('MAINTENANCE', 'ADMIN_CLOSURE') THEN 'MAINTENANCE' ELSE NULL END
                      ) IN (:sources)
                """);
            params.addValue("sources", sources);
        }

        sql.append("ORDER BY r.start_time ASC, r.ground_id ASC, r.id ASC");

        return jdbc.query(sql.toString(), params, (rs, rowNum) -> mapReservationRow(rs));
    }

    public Optional<CalendarEventDetailRow> findEventDetail(UUID reservationId) {
        String sql = """
            SELECT
                r.id                    AS reservation_id,
                r.tenant_id             AS tenant_id,
                v.id                    AS venue_id,
                v.name                  AS venue_name,
                v.timezone              AS venue_timezone,
                r.ground_id             AS ground_id,
                g.name                  AS ground_name,
                s.name                  AS sport_name,
                s.code                  AS sport_code,
                r.start_time            AS start_time,
                r.end_time              AS end_time,
                r.reservation_status    AS reservation_status,
                r.reservation_type      AS reservation_type,
                r.expires_at            AS expires_at,
                r.notes                 AS reservation_notes,
                r.created_at            AS created_at,
                r.updated_at            AS updated_at,
                bd.id                   AS booking_id,
                bd.booking_reference    AS booking_reference,
                bd.booking_source             AS booking_source,
                bd.price_snapshot_paise       AS price_snapshot_paise,
                CASE WHEN bd.id IS NOT NULL THEN COALESCE((
                    SELECT SUM(pr.amount_paise)
                    FROM payment_records pr
                    WHERE pr.booking_id = bd.id
                      AND pr.payment_record_status = 'RECORDED'
                ), 0) ELSE NULL END           AS collected_paise,
                bd.currency                   AS currency,
                bd.confirmed_at               AS confirmed_at,
                bd.cancelled_at               AS cancelled_at,
                bd.cancellation_reason        AS cancellation_reason,
                (bd.id IS NOT NULL AND bd.customer_id IS NULL) AS guest_customer,
                COALESCE(bd.customer_name, cu.full_name)       AS customer_name,
                COALESCE(bd.customer_phone, cu.phone)          AS customer_phone,
                COALESCE(bd.customer_email, cu.email)          AS customer_email,
                bd.external_platform_name                      AS external_platform_name,
                bd.external_booking_reference                  AS external_booking_reference,
                md.reason                     AS maintenance_reason,
                md.notes                      AS maintenance_notes,
                md.released_at                AS released_at,
                md.release_reason             AS release_reason,
                cb.full_name                  AS created_by_name
            FROM inventory_reservations r
            JOIN grounds g ON g.id = r.ground_id
            JOIN venues v ON v.id = g.venue_id
            JOIN sports s ON s.id = g.sport_id
            LEFT JOIN booking_details bd ON bd.reservation_id = r.id
            LEFT JOIN users cu ON cu.id = bd.customer_id
            LEFT JOIN maintenance_details md ON md.reservation_id = r.id
            LEFT JOIN users cb ON cb.id = COALESCE(bd.created_by_user_id, md.created_by, r.created_by)
            WHERE r.id = :reservationId
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("reservationId", reservationId);

        List<CalendarEventDetailRow> rows = jdbc.query(sql, params, (rs, rowNum) -> mapDetailRow(rs));
        return rows.stream().findFirst();
    }

    private CalendarReservationRow mapReservationRow(ResultSet rs) throws SQLException {
        return new CalendarReservationRow(
                rs.getObject("reservation_id", UUID.class),
                rs.getObject("ground_id", UUID.class),
                rs.getString("ground_name"),
                rs.getObject("sport_id", UUID.class),
                rs.getString("sport_name"),
                rs.getString("sport_code"),
                toInstant(rs.getTimestamp("start_time")),
                toInstant(rs.getTimestamp("end_time")),
                rs.getString("reservation_status"),
                rs.getString("reservation_type"),
                toInstant(rs.getTimestamp("expires_at")),
                toInstant(rs.getTimestamp("created_at")),
                rs.getObject("booking_id", UUID.class),
                rs.getString("booking_reference"),
                rs.getString("booking_source"),
                (Integer) rs.getObject("price_snapshot_paise"),
                rs.getString("currency"),
                rs.getObject("collected_paise") != null ? ((Number) rs.getObject("collected_paise")).intValue() : null,
                rs.getString("maintenance_reason")
        );
    }

    private CalendarEventDetailRow mapDetailRow(ResultSet rs) throws SQLException {
        return new CalendarEventDetailRow(
                rs.getObject("reservation_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("venue_id", UUID.class),
                rs.getString("venue_name"),
                rs.getString("venue_timezone"),
                rs.getObject("ground_id", UUID.class),
                rs.getString("ground_name"),
                rs.getString("sport_name"),
                rs.getString("sport_code"),
                toInstant(rs.getTimestamp("start_time")),
                toInstant(rs.getTimestamp("end_time")),
                rs.getString("reservation_status"),
                rs.getString("reservation_type"),
                toInstant(rs.getTimestamp("expires_at")),
                rs.getString("reservation_notes"),
                toInstant(rs.getTimestamp("created_at")),
                toInstant(rs.getTimestamp("updated_at")),
                rs.getObject("booking_id", UUID.class),
                rs.getString("booking_reference"),
                rs.getString("booking_source"),
                (Integer) rs.getObject("price_snapshot_paise"),
                rs.getObject("collected_paise") != null ? ((Number) rs.getObject("collected_paise")).intValue() : null,
                rs.getString("currency"),
                toInstant(rs.getTimestamp("confirmed_at")),
                toInstant(rs.getTimestamp("cancelled_at")),
                rs.getString("cancellation_reason"),
                rs.getBoolean("guest_customer"),
                rs.getString("customer_name"),
                rs.getString("customer_phone"),
                rs.getString("customer_email"),
                rs.getString("external_platform_name"),
                rs.getString("external_booking_reference"),
                rs.getString("maintenance_reason"),
                rs.getString("maintenance_notes"),
                toInstant(rs.getTimestamp("released_at")),
                rs.getString("release_reason"),
                rs.getString("created_by_name")
        );
    }

    private Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}

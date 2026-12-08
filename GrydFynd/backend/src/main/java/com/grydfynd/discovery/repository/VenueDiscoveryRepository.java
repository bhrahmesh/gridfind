package com.grydfynd.discovery.repository;

import com.grydfynd.discovery.dto.PublicGroundDto;
import com.grydfynd.discovery.dto.VenueDetailDto;
import com.grydfynd.discovery.dto.VenueSearchRequest;
import com.grydfynd.discovery.dto.VenueSummaryDto;
import com.grydfynd.discovery.enums.SortMode;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.*;

@Repository
public class VenueDiscoveryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public VenueDiscoveryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Projection for set-based availability-aware candidate grounds. */
    public record CandidateGround(
            UUID venueId,
            UUID groundId,
            String timezone,
            int slotDurationMinutes
    ) {}

    private static final String BASE_FILTER_WHERE = """
            WHERE v.is_published = TRUE
              AND v.venue_status = 'ACTIVE'
              AND v.deleted_at IS NULL
              AND t.tenant_status = 'ACTIVE'
              AND (:city IS NULL OR LOWER(v.city) = LOWER(:city))
              AND (:q IS NULL OR
                     v.name ILIKE '%' || :q || '%'
                  OR v.city ILIKE '%' || :q || '%'
                  OR COALESCE(v.address_line1, '') ILIKE '%' || :q || '%'
                  OR similarity(v.name, :q) > 0.2)
              AND (:sport IS NULL OR LOWER(s.name) = LOWER(:sport) OR LOWER(s.code) = LOWER(:sport))
              AND (:hasLocationFilter = FALSE OR :radiusMeters IS NULL OR
                     (v.location IS NOT NULL AND ST_DWithin(v.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, :radiusMeters)))
              AND (:maxPricePaise IS NULL OR EXISTS (
                     SELECT 1 FROM pricing_rules pr2
                     WHERE pr2.ground_id = g.id AND pr2.is_active = TRUE AND pr2.price_paise <= :maxPricePaise))
              AND (:minPricePaise IS NULL OR EXISTS (
                     SELECT 1 FROM pricing_rules pr3
                     WHERE pr3.ground_id = g.id AND pr3.is_active = TRUE AND pr3.price_paise >= :minPricePaise))
              AND (:hasAmenityFilter = FALSE OR (
                     SELECT COUNT(DISTINCT va_f.amenity_id)
                     FROM venue_amenities va_f
                     WHERE va_f.venue_id = v.id
                       AND va_f.amenity_id IN (:amenityIds)
                  ) = :amenityCount)
            """;

    // ----------------------------------------------------------------
    // Mode A: Public venue search (metadata filters)
    // ----------------------------------------------------------------
    public List<VenueSummaryDto> searchVenues(VenueSearchRequest req) {
        boolean hasLocation = req.hasLocation();
        String distanceExpr = hasLocation
                ? "ST_Distance(v.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)"
                : "CAST(NULL AS DOUBLE PRECISION)";

        String orderBy = buildOrderBy(req.getSort(), hasLocation, req.getQ());

        String sql = ("""
            SELECT
                v.id                AS venue_id,
                v.name              AS venue_name,
                v.slug              AS slug,
                v.description       AS description,
                v.city              AS city,
                v.state             AS state,
                v.address_line1     AS address_line1,
                v.latitude          AS latitude,
                v.longitude         AS longitude,
                vi.image_url        AS cover_image_url,
                STRING_AGG(DISTINCT s.name, ',') AS sports,
                STRING_AGG(DISTINCT am.name, ',') AS amenities,
                COUNT(DISTINCT g.id) AS ground_count,
                MIN(pr.price_paise) FILTER (WHERE pr.is_active = TRUE) AS starting_price_paise,
                __DISTANCE_EXPR__ AS distance_meters
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            JOIN sports s ON g.sport_id = s.id
            LEFT JOIN venue_images vi ON vi.venue_id = v.id AND vi.is_cover = TRUE
            LEFT JOIN venue_amenities va ON va.venue_id = v.id
            LEFT JOIN amenities am ON am.id = va.amenity_id
            LEFT JOIN pricing_rules pr ON pr.ground_id = g.id
            """ + BASE_FILTER_WHERE + """
            GROUP BY v.id, v.name, v.slug, v.description, v.city, v.state, v.address_line1,
                     v.latitude, v.longitude, vi.image_url, v.location
            ORDER BY __ORDER_BY__
            LIMIT :limit OFFSET :offset
            """)
            .replace("__DISTANCE_EXPR__", distanceExpr)
            .replace("__ORDER_BY__", orderBy);

        MapSqlParameterSource params = buildParams(req, hasLocation);
        return jdbc.query(sql, params, (rs, rowNum) -> mapVenueSummary(rs));
    }

    public long countVenues(VenueSearchRequest req) {
        boolean hasLocation = req.hasLocation();

        String sql = """
            SELECT COUNT(DISTINCT v.id)
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            JOIN sports s ON g.sport_id = s.id
            """ + BASE_FILTER_WHERE;

        MapSqlParameterSource params = buildParams(req, hasLocation);
        Long count = jdbc.queryForObject(sql, params, Long.class);
        return count != null ? count : 0L;
    }

    // ----------------------------------------------------------------
    // Mode B: Candidate grounds for set-based availability filtering
    // ----------------------------------------------------------------
    public List<CandidateGround> findCandidateGrounds(VenueSearchRequest req) {
        boolean hasLocation = req.hasLocation();

        String sql = """
            SELECT DISTINCT
                v.id                    AS venue_id,
                g.id                    AS ground_id,
                v.timezone              AS timezone,
                g.slot_duration_minutes AS slot_duration_minutes
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            JOIN sports s ON g.sport_id = s.id
            """ + BASE_FILTER_WHERE + """
            ORDER BY v.id, g.id
            """;

        MapSqlParameterSource params = buildParams(req, hasLocation);
        return jdbc.query(sql, params, (rs, rowNum) -> new CandidateGround(
                UUID.fromString(rs.getString("venue_id")),
                UUID.fromString(rs.getString("ground_id")),
                rs.getString("timezone"),
                rs.getInt("slot_duration_minutes")
        ));
    }

    /**
     * Fetches summary projections for a pre-filtered list of venue IDs
     * (used by Mode B after set-based availability filtering).
     */
    public List<VenueSummaryDto> findVenueSummariesByIds(List<UUID> venueIds, VenueSearchRequest req) {
        if (venueIds == null || venueIds.isEmpty()) {
            return Collections.emptyList();
        }
        boolean hasLocation = req.hasLocation();
        String distanceExpr = hasLocation
                ? "ST_Distance(v.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)"
                : "CAST(NULL AS DOUBLE PRECISION)";

        String sql = ("""
            SELECT
                v.id                AS venue_id,
                v.name              AS venue_name,
                v.slug              AS slug,
                v.description       AS description,
                v.city              AS city,
                v.state             AS state,
                v.address_line1     AS address_line1,
                v.latitude          AS latitude,
                v.longitude         AS longitude,
                vi.image_url        AS cover_image_url,
                STRING_AGG(DISTINCT s.name, ',') AS sports,
                STRING_AGG(DISTINCT am.name, ',') AS amenities,
                COUNT(DISTINCT g.id) AS ground_count,
                MIN(pr.price_paise) FILTER (WHERE pr.is_active = TRUE) AS starting_price_paise,
                __DISTANCE_EXPR__ AS distance_meters
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            JOIN sports s ON g.sport_id = s.id
            LEFT JOIN venue_images vi ON vi.venue_id = v.id AND vi.is_cover = TRUE
            LEFT JOIN venue_amenities va ON va.venue_id = v.id
            LEFT JOIN amenities am ON am.id = va.amenity_id
            LEFT JOIN pricing_rules pr ON pr.ground_id = g.id
            WHERE v.id IN (:venueIds)
            GROUP BY v.id, v.name, v.slug, v.description, v.city, v.state, v.address_line1,
                     v.latitude, v.longitude, vi.image_url, v.location
            """)
            .replace("__DISTANCE_EXPR__", distanceExpr);

        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("venueIds", venueIds);
        params.addValue("lat", hasLocation ? req.getLatitude() : null, Types.DOUBLE);
        params.addValue("lng", hasLocation ? req.getLongitude() : null, Types.DOUBLE);

        return jdbc.query(sql, params, (rs, rowNum) -> mapVenueSummary(rs));
    }

    // ----------------------------------------------------------------
    // Public venue detail
    // ----------------------------------------------------------------
    public Optional<VenueDetailDto> findPublicVenueById(UUID venueId) {
        String sql = """
            SELECT
                v.id, v.name, v.slug, v.description,
                v.address_line1, v.address_line2, v.city, v.state, v.postal_code,
                v.contact_phone, v.timezone, v.latitude, v.longitude,
                vi.image_url AS cover_image_url,
                STRING_AGG(DISTINCT s.name, ',') AS sports,
                STRING_AGG(DISTINCT am.name, ',') AS amenities
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            LEFT JOIN venue_images vi ON vi.venue_id = v.id AND vi.is_cover = TRUE
            LEFT JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            LEFT JOIN sports s ON g.sport_id = s.id
            LEFT JOIN venue_amenities va ON va.venue_id = v.id
            LEFT JOIN amenities am ON am.id = va.amenity_id
            WHERE v.id = :venueId
              AND v.is_published = TRUE
              AND v.venue_status = 'ACTIVE'
              AND v.deleted_at IS NULL
              AND t.tenant_status = 'ACTIVE'
            GROUP BY v.id, v.name, v.slug, v.description,
                     v.address_line1, v.address_line2, v.city, v.state, v.postal_code,
                     v.contact_phone, v.timezone, v.latitude, v.longitude, vi.image_url
            """;

        List<VenueDetailDto> results = jdbc.query(sql,
                Map.of("venueId", venueId),
                (rs, rowNum) -> {
                    VenueDetailDto dto = new VenueDetailDto();
                    dto.setVenueId(UUID.fromString(rs.getString("id")));
                    dto.setVenueName(rs.getString("name"));
                    dto.setSlug(rs.getString("slug"));
                    dto.setDescription(rs.getString("description"));
                    dto.setAddressLine1(rs.getString("address_line1"));
                    dto.setAddressLine2(rs.getString("address_line2"));
                    dto.setCity(rs.getString("city"));
                    dto.setState(rs.getString("state"));
                    dto.setPostalCode(rs.getString("postal_code"));
                    dto.setContactPhone(rs.getString("contact_phone"));
                    dto.setTimezone(rs.getString("timezone"));
                    dto.setCoverImageUrl(rs.getString("cover_image_url"));

                    BigDecimal lat = rs.getBigDecimal("latitude");
                    BigDecimal lng = rs.getBigDecimal("longitude");
                    if (lat != null) dto.setLatitude(lat.doubleValue());
                    if (lng != null) dto.setLongitude(lng.doubleValue());

                    String sports = rs.getString("sports");
                    dto.setSupportedSports(sports != null ? Arrays.asList(sports.split(",")) : Collections.emptyList());

                    String ams = rs.getString("amenities");
                    dto.setAmenities(ams != null ? Arrays.asList(ams.split(",")) : Collections.emptyList());

                    dto.setCurrency("INR");
                    return dto;
                });

        if (results.isEmpty()) return Optional.empty();

        VenueDetailDto detail = results.get(0);
        detail.setGalleryImages(findGalleryImages(venueId));
        return Optional.of(detail);
    }

    private List<String> findGalleryImages(UUID venueId) {
        String sql = "SELECT image_url FROM venue_images WHERE venue_id = :venueId ORDER BY sort_order ASC";
        return jdbc.query(sql, Map.of("venueId", venueId),
                (rs, rowNum) -> rs.getString("image_url"));
    }

    // ----------------------------------------------------------------
    // Public grounds for a venue
    // ----------------------------------------------------------------
    public List<PublicGroundDto> findPublicGroundsByVenueId(UUID venueId) {
        String sql = """
            SELECT
                g.id, g.name, g.description, g.ground_type, g.surface_type,
                g.capacity, g.slot_duration_minutes,
                s.name AS sport_name, s.code AS sport_code, s.icon AS sport_icon,
                MIN(pr.price_paise) FILTER (WHERE pr.is_active = TRUE) AS starting_price_paise
            FROM grounds g
            JOIN venues v ON g.venue_id = v.id
            JOIN tenants t ON v.tenant_id = t.id
            JOIN sports s ON g.sport_id = s.id
            LEFT JOIN pricing_rules pr ON pr.ground_id = g.id
            WHERE g.venue_id = :venueId
              AND g.deleted_at IS NULL
              AND g.ground_status = 'ACTIVE'
              AND v.is_published = TRUE
              AND v.venue_status = 'ACTIVE'
              AND v.deleted_at IS NULL
              AND t.tenant_status = 'ACTIVE'
            GROUP BY g.id, g.name, g.description, g.ground_type, g.surface_type,
                     g.capacity, g.slot_duration_minutes, s.name, s.code, s.icon
            ORDER BY g.created_at ASC
            """;

        return jdbc.query(sql, Map.of("venueId", venueId), (rs, rowNum) -> {
            PublicGroundDto dto = new PublicGroundDto();
            dto.setGroundId(UUID.fromString(rs.getString("id")));
            dto.setName(rs.getString("name"));
            dto.setDescription(rs.getString("description"));
            dto.setGroundType(rs.getString("ground_type"));
            dto.setSurfaceType(rs.getString("surface_type"));
            dto.setCapacity(rs.getInt("capacity"));
            dto.setSlotDurationMinutes(rs.getInt("slot_duration_minutes"));
            dto.setSport(rs.getString("sport_name"));
            dto.setSportCode(rs.getString("sport_code"));
            dto.setSportIcon(rs.getString("sport_icon"));
            int pricePaise = rs.getInt("starting_price_paise");
            if (!rs.wasNull()) {
                dto.setStartingPricePaise(pricePaise);
                dto.setStartingPriceDisplay(formatPaise(pricePaise));
            }
            return dto;
        });
    }

    // ----------------------------------------------------------------
    // Cities for autocomplete
    // ----------------------------------------------------------------
    public List<String> findPublishedCities() {
        String sql = """
            SELECT DISTINCT v.city
            FROM venues v
            JOIN tenants t ON v.tenant_id = t.id
            JOIN grounds g ON g.venue_id = v.id AND g.deleted_at IS NULL AND g.ground_status = 'ACTIVE'
            WHERE v.is_published = TRUE
              AND v.venue_status = 'ACTIVE'
              AND v.deleted_at IS NULL
              AND t.tenant_status = 'ACTIVE'
            ORDER BY v.city ASC
            LIMIT 100
            """;
        return jdbc.query(sql, Collections.emptyMap(), (rs, rowNum) -> rs.getString("city"));
    }

    // ----------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------
    private VenueSummaryDto mapVenueSummary(java.sql.ResultSet rs) throws java.sql.SQLException {
        VenueSummaryDto dto = new VenueSummaryDto();
        dto.setVenueId(UUID.fromString(rs.getString("venue_id")));
        dto.setVenueName(rs.getString("venue_name"));
        dto.setSlug(rs.getString("slug"));
        dto.setDescription(rs.getString("description"));
        dto.setCity(rs.getString("city"));
        dto.setState(rs.getString("state"));
        dto.setAddressLine1(rs.getString("address_line1"));
        dto.setCoverImageUrl(rs.getString("cover_image_url"));

        BigDecimal lat = rs.getBigDecimal("latitude");
        BigDecimal lng = rs.getBigDecimal("longitude");
        if (lat != null) dto.setLatitude(lat.doubleValue());
        if (lng != null) dto.setLongitude(lng.doubleValue());

        String sports = rs.getString("sports");
        dto.setSupportedSports(sports != null ? Arrays.asList(sports.split(",")) : Collections.emptyList());

        String ams = rs.getString("amenities");
        dto.setAmenities(ams != null ? Arrays.asList(ams.split(",")) : Collections.emptyList());

        dto.setEligibleGroundCount((int) rs.getLong("ground_count"));

        int pricePaise = rs.getInt("starting_price_paise");
        if (!rs.wasNull()) {
            dto.setStartingPricePaise(pricePaise);
            dto.setStartingPriceDisplay(formatPaise(pricePaise));
        }
        dto.setCurrency("INR");

        double dist = rs.getDouble("distance_meters");
        if (!rs.wasNull()) dto.setDistanceMeters(dist);

        return dto;
    }

    private MapSqlParameterSource buildParams(VenueSearchRequest req, boolean hasLocation) {
        List<UUID> amenityIds = req.getAmenityIds();
        boolean hasAmenityFilter = amenityIds != null && !amenityIds.isEmpty();

        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("city", req.getCity() != null && !req.getCity().isBlank() ? req.getCity().trim() : null, Types.VARCHAR);
        params.addValue("q", req.getQ() != null && !req.getQ().isBlank() ? req.getQ().trim() : null, Types.VARCHAR);
        params.addValue("sport", req.getSport() != null && !req.getSport().isBlank() ? req.getSport().trim() : null, Types.VARCHAR);
        params.addValue("hasLocationFilter", hasLocation, Types.BOOLEAN);
        params.addValue("lat", hasLocation ? req.getLatitude() : null, Types.DOUBLE);
        params.addValue("lng", hasLocation ? req.getLongitude() : null, Types.DOUBLE);
        params.addValue("radiusMeters", hasLocation ? req.getRadiusKm() * 1000.0 : null, Types.DOUBLE);
        params.addValue("maxPricePaise", req.getMaxPricePaise(), Types.INTEGER);
        params.addValue("minPricePaise", req.getMinPricePaise(), Types.INTEGER);
        params.addValue("hasAmenityFilter", hasAmenityFilter, Types.BOOLEAN);
        params.addValue("amenityIds", hasAmenityFilter ? amenityIds : List.of(UUID.fromString("00000000-0000-0000-0000-000000000000")));
        params.addValue("amenityCount", hasAmenityFilter ? amenityIds.stream().distinct().count() : 0L, Types.BIGINT);
        params.addValue("limit", req.getSize(), Types.INTEGER);
        params.addValue("offset", (long) req.getPage() * req.getSize(), Types.BIGINT);
        return params;
    }

    private String buildOrderBy(SortMode sort, boolean hasLocation, String q) {
        return switch (sort) {
            case DISTANCE_ASC -> hasLocation ? "distance_meters ASC NULLS LAST, v.name ASC, v.id ASC" : "v.name ASC, v.id ASC";
            case PRICE_ASC    -> "starting_price_paise ASC NULLS LAST, v.name ASC, v.id ASC";
            case PRICE_DESC   -> "starting_price_paise DESC NULLS LAST, v.name ASC, v.id ASC";
            case NAME_ASC     -> "v.name ASC, v.id ASC";
            default -> (q != null && !q.isBlank())
                    ? "similarity(v.name, :q) DESC, v.name ASC, v.id ASC"
                    : "v.name ASC, v.id ASC";
        };
    }

    public static String formatPaise(int paise) {
        int rupees = paise / 100;
        return "₹" + String.format("%,d", rupees);
    }
}

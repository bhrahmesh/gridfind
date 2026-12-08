package com.grydfynd.pos.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.service.ReservationAcquisitionService;
import com.grydfynd.common.exception.RateLimitExceededException;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.dto.GroundAvailabilityResponse;
import com.grydfynd.inventory.dto.SlotDto;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.SlotStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.service.PricingCalculationService;
import com.grydfynd.inventory.service.SlotGenerationService;
import com.grydfynd.payment.dto.PaymentRecordResponse;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.BookingPaymentStatus;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.service.OfflinePaymentService;
import com.grydfynd.pos.dto.*;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.PricingRule;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.GroundRepository;
import com.grydfynd.venue.repository.PricingRuleRepository;
import com.grydfynd.venue.repository.VenueRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PosQueryService {

    private static final int LOOKUP_RATE_LIMIT_MAX = 30;
    private static final long LOOKUP_WINDOW_MS = 60_000L;
    private static final String RECEIPT_DISCLAIMER =
            "Staff-recorded booking acknowledgement. Not a statutory GST tax invoice.";
    private static final String SUMMARY_DISCLAIMER =
            "Amounts reflect staff-recorded offline collections (CASH / UPI_OFFLINE) only; not gateway-verified settlements.";

    private final ConcurrentHashMap<String, Deque<Long>> lookupRateLimiter = new ConcurrentHashMap<>();

    private final TenantAccessService tenantAccessService;
    private final VenueRepository venueRepository;
    private final GroundRepository groundRepository;
    private final UserRepository userRepository;
    private final SlotGenerationService slotGenerationService;
    private final PricingRuleRepository pricingRuleRepository;
    private final PricingCalculationService pricingService;
    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final ReservationAcquisitionService acquisitionService;
    private final NamedParameterJdbcTemplate jdbc;

    public PosQueryService(
            TenantAccessService tenantAccessService,
            VenueRepository venueRepository,
            GroundRepository groundRepository,
            UserRepository userRepository,
            SlotGenerationService slotGenerationService,
            PricingRuleRepository pricingRuleRepository,
            PricingCalculationService pricingService,
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            PaymentRecordRepository paymentRecordRepository,
            ReservationAcquisitionService acquisitionService,
            NamedParameterJdbcTemplate jdbc) {
        this.tenantAccessService = tenantAccessService;
        this.venueRepository = venueRepository;
        this.groundRepository = groundRepository;
        this.userRepository = userRepository;
        this.slotGenerationService = slotGenerationService;
        this.pricingRuleRepository = pricingRuleRepository;
        this.pricingService = pricingService;
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.acquisitionService = acquisitionService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<PosVenueDto> getAuthorizedVenues(UUID tenantId, UUID actorUserId) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        List<Venue> venues = venueRepository.findAllByTenantIdActive(tenantId).stream()
                .filter(v -> v.getVenueStatus() == VenueStatus.ACTIVE)
                .toList();

        List<PosVenueDto> result = new ArrayList<>();
        for (Venue venue : venues) {
            List<Ground> grounds = groundRepository.findAllByVenueIdActive(venue.getId()).stream()
                    .filter(g -> g.getGroundStatus() == GroundStatus.ACTIVE)
                    .filter(g -> !ctx.hasGroundRestriction() || ctx.assignedGroundIds().contains(g.getId()))
                    .toList();

            if (ctx.hasGroundRestriction() && grounds.isEmpty()) {
                continue;
            }

            PosVenueDto vDto = new PosVenueDto();
            vDto.setVenueId(venue.getId());
            vDto.setName(venue.getName());
            vDto.setCity(venue.getCity());
            vDto.setTimezone(venue.getTimezone());
            vDto.setVenueStatus(venue.getVenueStatus().name());
            vDto.setGrounds(grounds.stream().map(g -> {
                PosVenueDto.PosGroundDto gDto = new PosVenueDto.PosGroundDto();
                gDto.setGroundId(g.getId());
                gDto.setName(g.getName());
                gDto.setSportName(g.getSport().getName());
                gDto.setSportCode(g.getSport().getCode());
                gDto.setGroundType(g.getGroundType().name());
                gDto.setGroundStatus(g.getGroundStatus().name());
                gDto.setSlotDurationMinutes(g.getSlotDurationMinutes());
                gDto.setCapacity(g.getCapacity());
                return gDto;
            }).toList());
            result.add(vDto);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public PosAvailabilityResponse getAvailability(
            UUID tenantId, UUID groundId, LocalDate date, UUID actorUserId) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found: " + groundId));
        tenantAccessService.requireGroundScope(ctx, ground, tenantId);

        LocalDate targetDate = date != null ? date : LocalDate.now(ZoneId.of(ground.getVenue().getTimezone()));
        GroundAvailabilityResponse base = slotGenerationService.generateForDate(groundId, targetDate, false);

        Instant now = Instant.now();
        ZoneId zoneId = ZoneId.of(ground.getVenue().getTimezone());
        List<PricingRule> rules = pricingRuleRepository.findAllActiveByGroundId(groundId);

        // Pre-fetch active blockers for the day to check in-progress slot eligibility if present
        ZonedDateTime dayStart = targetDate.atStartOfDay(zoneId);
        ZonedDateTime dayEnd = targetDate.plusDays(1).atStartOfDay(zoneId);
        List<ReservationStatus> blockingStatuses = List.of(
                ReservationStatus.HELD, ReservationStatus.PAYMENT_PENDING,
                ReservationStatus.CONFIRMED, ReservationStatus.MAINTENANCE);
        List<InventoryReservation> blockers = reservationRepository.findBlockingReservations(
                groundId, blockingStatuses, dayStart.toInstant(), dayEnd.toInstant());

        List<PosAvailabilityResponse.PosSlotDto> posSlots = new ArrayList<>(base.getSlots().size());
        int availableCount = 0;

        for (SlotDto s : base.getSlots()) {
            boolean walkInInProgress = false;
            SlotStatus status = s.getStatus();
            Integer pricePaise = s.getPricePaise();

            if (status == SlotStatus.PAST
                    && acquisitionService.isInProgressWalkInEligible(s.getStartTime(), s.getEndTime(), now)) {
                boolean isBlocked = blockers.stream()
                        .filter(b -> !(b.getReservationStatus() == ReservationStatus.HELD
                                && b.getExpiresAt() != null && now.isAfter(b.getExpiresAt())))
                        .anyMatch(b -> b.getStartTime().isBefore(s.getEndTime())
                                && b.getEndTime().isAfter(s.getStartTime()));
                if (!isBlocked) {
                    Optional<Integer> p = pricingService.calculatePrice(
                            rules, ZonedDateTime.ofInstant(s.getStartTime(), zoneId));
                    if (p.isPresent()) {
                        status = SlotStatus.AVAILABLE;
                        pricePaise = p.get();
                        walkInInProgress = true;
                    }
                }
            }

            boolean walkInEligible = status == SlotStatus.AVAILABLE;
            if (walkInEligible) {
                availableCount++;
            }
            posSlots.add(new PosAvailabilityResponse.PosSlotDto(
                    s.getStartTime(), s.getEndTime(), status, pricePaise, walkInEligible, walkInInProgress));
        }

        PosAvailabilityResponse resp = new PosAvailabilityResponse();
        resp.setGroundId(base.getGroundId());
        resp.setGroundName(base.getGroundName());
        resp.setVenueId(base.getVenueId());
        resp.setVenueName(base.getVenueName());
        resp.setDate(base.getDate());
        resp.setTimezone(base.getTimezone());
        resp.setSlotDurationMinutes(base.getSlotDurationMinutes());
        resp.setTotalSlots(posSlots.size());
        resp.setAvailableSlots(availableCount);
        resp.setServerTime(now);
        resp.setSlots(posSlots);
        return resp;
    }

    @Transactional(readOnly = true)
    public CustomerLookupResponse lookupCustomer(
            UUID tenantId, UUID actorUserId, CustomerLookupRequest request) {
        tenantAccessService.requirePosAccess(actorUserId, tenantId);
        enforceLookupRateLimit(tenantId, actorUserId);

        if (request == null || (request.getCustomerId() == null && (request.getPhone() == null || request.getPhone().isBlank()))) {
            throw new IllegalArgumentException("Provide an exact customerId or phone number to look up");
        }

        if (request.getCustomerId() != null) {
            return userRepository.findById(request.getCustomerId())
                    .filter(u -> u.getDeletedAt() == null
                            && u.getAccountStatus() == com.grydfynd.auth.enums.AccountStatus.ACTIVE)
                    .map(u -> CustomerLookupResponse.of(
                            new CustomerLookupResponse.CustomerSummary(u.getId(), u.getFullName(), u.getPhone())))
                    .orElseGet(CustomerLookupResponse::notFound);
        }

        String rawPhone = request.getPhone().trim();
        String digits = rawPhone.replaceAll("[^0-9]", "");
        if (digits.length() < 10) {
            throw new IllegalArgumentException("Exact phone lookup requires at least 10 digits");
        }

        List<User> matches = userRepository.findActiveByExactPhone(rawPhone, digits);
        if (matches.size() != 1) {
            // Never guess or associate on ambiguous matches
            return CustomerLookupResponse.notFound();
        }
        User u = matches.get(0);
        return CustomerLookupResponse.of(
                new CustomerLookupResponse.CustomerSummary(u.getId(), u.getFullName(), u.getPhone()));
    }

    @Transactional(readOnly = true)
    public PosBookingListResponse listBookings(
            UUID tenantId,
            UUID actorUserId,
            UUID venueId,
            UUID groundId,
            String source,
            LocalDate fromDate,
            LocalDate toDate,
            String status,
            String paymentStatus,
            UUID filterActorUserId,
            String bookingReference,
            int page,
            int size) {

        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);

        StringBuilder baseFrom = new StringBuilder("""
            FROM booking_details bd
            JOIN inventory_reservations r ON r.id = bd.reservation_id
            JOIN grounds g ON g.id = r.ground_id
            JOIN venues v ON v.id = g.venue_id
            JOIN sports s ON s.id = g.sport_id
            LEFT JOIN users cu ON cu.id = bd.customer_id
            LEFT JOIN users cb ON cb.id = COALESCE(bd.created_by_user_id, r.created_by)
            WHERE bd.tenant_id = :tenantId
            """);

        MapSqlParameterSource params = new MapSqlParameterSource().addValue("tenantId", tenantId);

        if (ctx.hasGroundRestriction()) {
            baseFrom.append(" AND r.ground_id IN (:allowedGroundIds)\n");
            params.addValue("allowedGroundIds", ctx.assignedGroundIds());
        }
        if (venueId != null) {
            baseFrom.append(" AND v.id = :venueId\n");
            params.addValue("venueId", venueId);
        }
        if (groundId != null) {
            baseFrom.append(" AND g.id = :groundId\n");
            params.addValue("groundId", groundId);
        }
        if (source != null && !source.isBlank()) {
            baseFrom.append(" AND bd.booking_source = :source\n");
            params.addValue("source", source.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            baseFrom.append(" AND r.reservation_status = :status\n");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (filterActorUserId != null) {
            if (!ctx.canViewFinancialSummary() && !filterActorUserId.equals(actorUserId)) {
                throw new AccessDeniedException("Access denied: Ground staff can only filter bookings by their own actor ID.");
            }
            baseFrom.append(" AND COALESCE(bd.created_by_user_id, r.created_by) = :actorUserId\n");
            params.addValue("actorUserId", filterActorUserId);
        }
        if (bookingReference != null && !bookingReference.isBlank()) {
            baseFrom.append(" AND UPPER(bd.booking_reference) = :bookingRef\n");
            params.addValue("bookingRef", bookingReference.trim().toUpperCase());
        }
        if (fromDate != null || toDate != null) {
            ZoneId tz = ZoneId.of("Asia/Kolkata");
            if (venueId != null) {
                Optional<Venue> v = venueRepository.findByIdActive(venueId);
                if (v.isPresent()) tz = ZoneId.of(v.get().getTimezone());
            }
            if (fromDate != null) {
                Instant startInst = fromDate.atStartOfDay(tz).toInstant();
                baseFrom.append(" AND r.start_time >= :fromInst\n");
                params.addValue("fromInst", Timestamp.from(startInst), Types.TIMESTAMP);
            }
            if (toDate != null) {
                Instant endInst = toDate.plusDays(1).atStartOfDay(tz).toInstant();
                baseFrom.append(" AND r.start_time < :toInst\n");
                params.addValue("toInst", Timestamp.from(endInst), Types.TIMESTAMP);
            }
        }

        String paymentSumExpr = """
            COALESCE((
                SELECT SUM(pr.amount_paise)
                FROM payment_records pr
                WHERE pr.booking_id = bd.id
                  AND pr.payment_record_status = 'RECORDED'
            ), 0)
            """;

        if (paymentStatus != null && !paymentStatus.isBlank()) {
            String ps = paymentStatus.trim().toUpperCase();
            switch (ps) {
                case "UNPAID" -> baseFrom.append(" AND ").append(paymentSumExpr).append(" = 0\n");
                case "PAID" -> baseFrom.append(" AND ").append(paymentSumExpr).append(" >= bd.price_snapshot_paise\n");
                case "PARTIALLY_PAID" -> baseFrom.append(" AND ").append(paymentSumExpr)
                        .append(" > 0 AND ").append(paymentSumExpr).append(" < bd.price_snapshot_paise\n");
                default -> throw new IllegalArgumentException("Unsupported paymentStatus filter: " + paymentStatus);
            }
        }

        String countSql = "SELECT COUNT(*) " + baseFrom;
        Long totalCount = jdbc.queryForObject(countSql, params, Long.class);
        long total = totalCount != null ? totalCount : 0L;

        String dataSql = """
            SELECT
                bd.id                         AS booking_id,
                bd.booking_reference          AS booking_reference,
                r.id                          AS reservation_id,
                bd.tenant_id                  AS tenant_id,
                v.id                          AS venue_id,
                v.name                        AS venue_name,
                v.timezone                    AS venue_timezone,
                g.id                          AS ground_id,
                g.name                        AS ground_name,
                s.name                        AS sport_name,
                r.start_time                  AS start_time,
                r.end_time                    AS end_time,
                r.reservation_status          AS reservation_status,
                bd.booking_source             AS booking_source,
                bd.customer_id                AS customer_id,
                COALESCE(bd.customer_name, cu.full_name)   AS customer_name,
                COALESCE(bd.customer_phone, cu.phone)      AS customer_phone,
                COALESCE(bd.customer_email, cu.email)      AS customer_email,
                COALESCE(bd.created_by_user_id, r.created_by) AS created_by_user_id,
                cb.full_name                  AS created_by_name,
                COALESCE(bd.operational_notes, r.notes) AS notes,
                bd.external_platform_name     AS external_platform_name,
                bd.external_booking_reference AS external_booking_reference,
                bd.price_snapshot_paise       AS price_snapshot_paise,
                bd.currency                   AS currency,
                bd.confirmed_at               AS confirmed_at,
                bd.cancelled_at               AS cancelled_at,
                bd.cancellation_reason        AS cancellation_reason,
                bd.created_at                 AS created_at,
                """ + paymentSumExpr + " AS collected_paise\n" + baseFrom + """
            ORDER BY r.start_time DESC, bd.created_at DESC
            LIMIT :limit OFFSET :offset
            """;

        params.addValue("limit", safeSize);
        params.addValue("offset", safePage * safeSize);

        List<AssistedBookingResponse> items = jdbc.query(dataSql, params, (rs, rowNum) -> {
            UUID bId = rs.getObject("booking_id", UUID.class);
            UUID custId = rs.getObject("customer_id", UUID.class);
            String tz = rs.getString("venue_timezone");
            ZoneId zoneId = ZoneId.of(tz);
            Instant st = rs.getTimestamp("start_time").toInstant();
            Instant en = rs.getTimestamp("end_time").toInstant();
            int price = rs.getInt("price_snapshot_paise");
            int collected = rs.getInt("collected_paise");
            int outstanding = Math.max(0, price - collected);
            String resStatus = rs.getString("reservation_status");

            AssistedBookingResponse dto = new AssistedBookingResponse();
            dto.setBookingId(bId);
            dto.setBookingReference(rs.getString("booking_reference"));
            dto.setReservationId(rs.getObject("reservation_id", UUID.class));
            dto.setTenantId(rs.getObject("tenant_id", UUID.class));
            dto.setVenueId(rs.getObject("venue_id", UUID.class));
            dto.setVenueName(rs.getString("venue_name"));
            dto.setVenueTimezone(tz);
            dto.setGroundId(rs.getObject("ground_id", UUID.class));
            dto.setGroundName(rs.getString("ground_name"));
            dto.setSportName(rs.getString("sport_name"));
            dto.setStartTime(st);
            dto.setEndTime(en);
            dto.setLocalStartTime(OffsetDateTime.ofInstant(st, zoneId).toString());
            dto.setLocalEndTime(OffsetDateTime.ofInstant(en, zoneId).toString());
            dto.setDurationMinutes(Duration.between(st, en).toMinutes());
            dto.setReservationStatus(resStatus);
            dto.setBookingSource(rs.getString("booking_source"));
            dto.setGuestCustomer(custId == null);
            dto.setCustomerId(custId);
            dto.setCustomerName(rs.getString("customer_name"));
            if (ctx.canViewFinancialSummary()) {
                dto.setCustomerPhone(rs.getString("customer_phone"));
                dto.setCustomerEmail(rs.getString("customer_email"));
            }
            dto.setCreatedByUserId(rs.getObject("created_by_user_id", UUID.class));
            dto.setCreatedByName(rs.getString("created_by_name"));
            dto.setNotes(rs.getString("notes"));
            dto.setExternalPlatformName(rs.getString("external_platform_name"));
            dto.setExternalBookingReference(rs.getString("external_booking_reference"));
            dto.setPriceSnapshotPaise(price);
            dto.setCollectedPaise(collected);
            dto.setOutstandingPaise(outstanding);
            dto.setCurrency(rs.getString("currency"));
            dto.setPaymentStatus(BookingPaymentStatus.derive(price, collected).name());
            dto.setCancellable(ctx.canCancelBookings()
                    && ("HELD".equals(resStatus) || "CONFIRMED".equals(resStatus)));
            dto.setCanRecordPayment(ctx.canCollectOfflinePayments()
                    && "CONFIRMED".equals(resStatus) && outstanding > 0);
            dto.setReceiptDisclaimer(RECEIPT_DISCLAIMER);
            Timestamp confTs = rs.getTimestamp("confirmed_at");
            Timestamp cancTs = rs.getTimestamp("cancelled_at");
            dto.setConfirmedAt(confTs != null ? confTs.toInstant() : null);
            dto.setCancelledAt(cancTs != null ? cancTs.toInstant() : null);
            dto.setCancellationReason(rs.getString("cancellation_reason"));
            dto.setCreatedAt(rs.getTimestamp("created_at").toInstant());
            dto.setReceiptGeneratedAt(Instant.now());
            return dto;
        });

        int totalPages = safeSize > 0 ? (int) Math.ceil((double) total / safeSize) : 0;
        return new PosBookingListResponse(items, safePage, safeSize, total, totalPages);
    }

    @Transactional(readOnly = true)
    public AssistedBookingResponse getBookingDetail(UUID tenantId, UUID bookingId, UUID actorUserId) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Booking does not belong to this tenant.");
        }
        tenantAccessService.requireGroundScope(ctx, booking.getReservation().getGround(), tenantId);
        return toDetailedResponse(booking, ctx);
    }

    public AssistedBookingResponse toDetailedResponse(
            BookingDetails booking, TenantAccessService.PosAccessContext ctx) {
        InventoryReservation res = booking.getReservation();
        Ground g = res.getGround();
        Venue v = g.getVenue();
        ZoneId zoneId = ZoneId.of(v.getTimezone());

        List<PaymentRecord> paymentEntities = paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(booking.getId());
        List<PaymentRecordResponse> paymentDtos = paymentEntities.stream()
                .map(OfflinePaymentService::toResponse)
                .toList();

        int collected = paymentEntities.stream()
                .filter(p -> p.getPaymentRecordStatus() == com.grydfynd.payment.enums.PaymentRecordStatus.RECORDED)
                .mapToInt(PaymentRecord::getAmountPaise)
                .sum();
        int price = booking.getPriceSnapshotPaise();
        int outstanding = Math.max(0, price - collected);

        boolean showContacts = ctx.canViewFinancialSummary()
                || (booking.getCreatedByUser() != null && booking.getCreatedByUser().getId().equals(ctx.user().getId()));

        AssistedBookingResponse dto = new AssistedBookingResponse();
        dto.setBookingId(booking.getId());
        dto.setBookingReference(booking.getBookingReference());
        dto.setReservationId(res.getId());
        dto.setTenantId(booking.getTenant().getId());
        dto.setVenueId(v.getId());
        dto.setVenueName(v.getName());
        dto.setVenueTimezone(v.getTimezone());
        dto.setGroundId(g.getId());
        dto.setGroundName(g.getName());
        dto.setSportName(g.getSport().getName());
        dto.setStartTime(res.getStartTime());
        dto.setEndTime(res.getEndTime());
        dto.setLocalStartTime(OffsetDateTime.ofInstant(res.getStartTime(), zoneId).toString());
        dto.setLocalEndTime(OffsetDateTime.ofInstant(res.getEndTime(), zoneId).toString());
        dto.setDurationMinutes(Duration.between(res.getStartTime(), res.getEndTime()).toMinutes());
        dto.setReservationStatus(res.getReservationStatus().name());
        dto.setBookingSource(booking.getBookingSource().name());
        dto.setGuestCustomer(booking.getCustomer() == null);
        dto.setCustomerId(booking.getCustomer() != null ? booking.getCustomer().getId() : null);
        dto.setCustomerName(booking.getCustomerName() != null
                ? booking.getCustomerName()
                : (booking.getCustomer() != null ? booking.getCustomer().getFullName() : null));
        if (showContacts) {
            dto.setCustomerPhone(booking.getCustomerPhone() != null
                    ? booking.getCustomerPhone()
                    : (booking.getCustomer() != null ? booking.getCustomer().getPhone() : null));
            dto.setCustomerEmail(booking.getCustomerEmail() != null
                    ? booking.getCustomerEmail()
                    : (booking.getCustomer() != null ? booking.getCustomer().getEmail() : null));
        }
        User creator = booking.getCreatedByUser() != null ? booking.getCreatedByUser() : res.getCreatedBy();
        dto.setCreatedByUserId(creator != null ? creator.getId() : null);
        dto.setCreatedByName(creator != null ? creator.getFullName() : null);
        dto.setNotes(booking.getOperationalNotes() != null ? booking.getOperationalNotes() : res.getNotes());
        dto.setExternalPlatformName(booking.getExternalPlatformName());
        dto.setExternalBookingReference(booking.getExternalBookingReference());
        dto.setPriceSnapshotPaise(price);
        dto.setCollectedPaise(collected);
        dto.setOutstandingPaise(outstanding);
        dto.setCurrency(booking.getCurrency());
        dto.setPaymentStatus(BookingPaymentStatus.derive(price, collected).name());
        dto.setPayments(paymentDtos);
        dto.setCancellable(ctx.canCancelBookings()
                && (res.getReservationStatus() == ReservationStatus.HELD
                        || res.getReservationStatus() == ReservationStatus.CONFIRMED));
        dto.setCanRecordPayment(ctx.canCollectOfflinePayments()
                && res.getReservationStatus() == ReservationStatus.CONFIRMED
                && outstanding > 0);
        dto.setReceiptDisclaimer(RECEIPT_DISCLAIMER);
        dto.setConfirmedAt(booking.getConfirmedAt());
        dto.setCancelledAt(booking.getCancelledAt());
        dto.setCancellationReason(booking.getCancellationReason());
        dto.setCreatedAt(booking.getCreatedAt());
        dto.setReceiptGeneratedAt(Instant.now());
        return dto;
    }

    @Transactional(readOnly = true)
    public PosDailySummaryResponse getDailySummary(
            UUID tenantId, UUID venueId, LocalDate date, UUID actorUserId) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);

        Venue venue;
        if (venueId != null) {
            venue = venueRepository.findByIdActive(venueId)
                    .orElseThrow(() -> new ResourceNotFoundException("Venue not found: " + venueId));
            if (!venue.getTenant().getId().equals(tenantId)) {
                throw new AccessDeniedException("Access denied: Venue does not belong to this tenant.");
            }
        } else {
            List<Venue> tenantVenues = venueRepository.findAllByTenantIdActive(tenantId);
            if (tenantVenues.isEmpty()) {
                ZoneId defaultZone = ZoneId.of("Asia/Kolkata");
                LocalDate fallbackDate = date != null ? date : LocalDate.now(defaultZone);
                PosDailySummaryResponse empty = new PosDailySummaryResponse();
                empty.setTenantId(tenantId);
                empty.setVenueId(null);
                empty.setVenueName("No active venues yet");
                empty.setVenueTimezone(defaultZone.getId());
                empty.setDate(fallbackDate);
                empty.setFinancialsVisible(ctx.canViewFinancialSummary());
                if (ctx.canViewFinancialSummary()) {
                    empty.setScheduledConfirmedBookingValuePaise(0L);
                    empty.setScheduledOutstandingBalancePaise(0L);
                    empty.setPaymentsReceivedTodayCashPaise(0L);
                    empty.setPaymentsReceivedTodayUpiOfflinePaise(0L);
                    empty.setPaymentsReceivedTodayTotalPaise(0L);
                    empty.setPaymentBasisDisclaimer(SUMMARY_DISCLAIMER);
                }
                empty.setGeneratedAt(Instant.now());
                return empty;
            }
            venue = tenantVenues.get(0);
        }

        ZoneId zoneId = ZoneId.of(venue.getTimezone());
        LocalDate targetDate = date != null ? date : LocalDate.now(zoneId);
        Instant dayStart = targetDate.atStartOfDay(zoneId).toInstant();
        Instant dayEnd = targetDate.plusDays(1).atStartOfDay(zoneId).toInstant();

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", tenantId)
                .addValue("venueId", venue.getId())
                .addValue("dayStart", Timestamp.from(dayStart), Types.TIMESTAMP)
                .addValue("dayEnd", Timestamp.from(dayEnd), Types.TIMESTAMP);

        String groundScopeClause = "";
        if (ctx.hasGroundRestriction()) {
            groundScopeClause = " AND g.id IN (:allowedGroundIds) ";
            params.addValue("allowedGroundIds", ctx.assignedGroundIds());
        }

        // 1. Created during selected venue-timezone day
        String createdSql = """
            SELECT bd.booking_source, COUNT(*) AS cnt
            FROM booking_details bd
            JOIN inventory_reservations r ON r.id = bd.reservation_id
            JOIN grounds g ON g.id = r.ground_id
            WHERE bd.tenant_id = :tenantId
              AND g.venue_id = :venueId
              AND bd.created_at >= :dayStart
              AND bd.created_at < :dayEnd
            """ + groundScopeClause + """
            GROUP BY bd.booking_source
            """;

        long walkIn = 0, phone = 0, whatsapp = 0, ownerCreated = 0, external = 0, online = 0, posLegacy = 0;
        for (Map<String, Object> row : jdbc.queryForList(createdSql, params)) {
            String src = String.valueOf(row.get("booking_source"));
            long cnt = ((Number) row.get("cnt")).longValue();
            switch (src) {
                case "WALK_IN" -> walkIn = cnt;
                case "PHONE" -> phone = cnt;
                case "WHATSAPP" -> whatsapp = cnt;
                case "OWNER_CREATED" -> ownerCreated = cnt;
                case "EXTERNAL" -> external = cnt;
                case "STAFF_POS" -> posLegacy = cnt;
                case "CUSTOMER_APP" -> online = cnt;
            }
        }
        long createdAssisted = walkIn + phone + whatsapp + ownerCreated + external + posLegacy;

        // 2. Scheduled to start on selected venue-timezone day
        String scheduledSql = """
            SELECT
                r.reservation_status,
                bd.booking_source,
                bd.price_snapshot_paise,
                COALESCE((
                    SELECT SUM(pr.amount_paise) FROM payment_records pr
                    WHERE pr.booking_id = bd.id AND pr.payment_record_status = 'RECORDED'
                ), 0) AS collected_paise
            FROM booking_details bd
            JOIN inventory_reservations r ON r.id = bd.reservation_id
            JOIN grounds g ON g.id = r.ground_id
            WHERE bd.tenant_id = :tenantId
              AND g.venue_id = :venueId
              AND r.start_time >= :dayStart
              AND r.start_time < :dayEnd
            """ + groundScopeClause;

        long schedConfirmed = 0, schedCancelled = 0, schedAssisted = 0;
        long schedConfirmedValue = 0, schedOutstanding = 0;

        for (Map<String, Object> row : jdbc.queryForList(scheduledSql, params)) {
            String st = String.valueOf(row.get("reservation_status"));
            String src = String.valueOf(row.get("booking_source"));
            int price = ((Number) row.get("price_snapshot_paise")).intValue();
            int coll = ((Number) row.get("collected_paise")).intValue();

            if (!"CUSTOMER_APP".equals(src) && "CONFIRMED".equals(st)) {
                schedAssisted++;
            }
            if ("CONFIRMED".equals(st)) {
                schedConfirmed++;
                schedConfirmedValue += price;
                schedOutstanding += Math.max(0, price - coll);
            } else if ("CANCELLED".equals(st)) {
                schedCancelled++;
            }
        }

        PosDailySummaryResponse resp = new PosDailySummaryResponse();
        resp.setTenantId(tenantId);
        resp.setVenueId(venue.getId());
        resp.setVenueName(venue.getName());
        resp.setVenueTimezone(venue.getTimezone());
        resp.setDate(targetDate);
        resp.setFinancialsVisible(ctx.canViewFinancialSummary());
        resp.setCreatedAssistedBookingsCount(createdAssisted);
        resp.setCreatedOnlineBookingsCount(online);
        resp.setCreatedWalkInCount(walkIn);
        resp.setCreatedPhoneCount(phone);
        resp.setCreatedWhatsAppCount(whatsapp);
        resp.setCreatedOwnerCreatedCount(ownerCreated);
        resp.setCreatedExternalCount(external);
        resp.setScheduledConfirmedCount(schedConfirmed);
        resp.setScheduledCancelledCount(schedCancelled);
        resp.setScheduledAssistedCount(schedAssisted);
        resp.setGeneratedAt(Instant.now());

        if (ctx.canViewFinancialSummary()) {
            // 3. Offline payments physically received during selected venue-timezone day
            String receivedSql = """
                SELECT pr.payment_method, COALESCE(SUM(pr.amount_paise), 0) AS total_paise
                FROM payment_records pr
                JOIN booking_details bd ON bd.id = pr.booking_id
                JOIN inventory_reservations r ON r.id = bd.reservation_id
                JOIN grounds g ON g.id = r.ground_id
                WHERE pr.tenant_id = :tenantId
                  AND g.venue_id = :venueId
                  AND pr.payment_record_status = 'RECORDED'
                  AND pr.received_at >= :dayStart
                  AND pr.received_at < :dayEnd
                GROUP BY pr.payment_method
                """;
            long cashPaise = 0, upiPaise = 0;
            for (Map<String, Object> row : jdbc.queryForList(receivedSql, params)) {
                String method = String.valueOf(row.get("payment_method"));
                long amt = ((Number) row.get("total_paise")).longValue();
                if (PaymentMethod.CASH.name().equals(method)) {
                    cashPaise += amt;
                } else if (PaymentMethod.UPI_OFFLINE.name().equals(method)) {
                    upiPaise += amt;
                }
            }
            resp.setScheduledConfirmedBookingValuePaise(schedConfirmedValue);
            resp.setScheduledOutstandingBalancePaise(schedOutstanding);
            resp.setPaymentsReceivedTodayCashPaise(cashPaise);
            resp.setPaymentsReceivedTodayUpiOfflinePaise(upiPaise);
            resp.setPaymentsReceivedTodayTotalPaise(cashPaise + upiPaise);
            resp.setPaymentBasisDisclaimer(SUMMARY_DISCLAIMER);
        }

        return resp;
    }

    private void enforceLookupRateLimit(UUID tenantId, UUID actorUserId) {
        String key = tenantId + ":" + actorUserId;
        long now = System.currentTimeMillis();
        Deque<Long> window = lookupRateLimiter.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > LOOKUP_WINDOW_MS) {
                window.pollFirst();
            }
            if (window.size() >= LOOKUP_RATE_LIMIT_MAX) {
                throw new RateLimitExceededException(
                        "Customer lookup rate limit exceeded. Please wait before trying again.");
            }
            window.addLast(now);
        }
    }
}

package com.grydfynd.pos.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.IdempotencyRecord;
import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.IdempotencyRecordRepository;
import com.grydfynd.booking.service.IdempotencyService;
import com.grydfynd.booking.service.ReservationAcquisitionService;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.DuplicateResourceException;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.service.OfflinePaymentService;
import com.grydfynd.pos.dto.AssistedBookingResponse;
import com.grydfynd.pos.dto.BookingPriceQuoteRequest;
import com.grydfynd.pos.dto.BookingPriceQuoteResponse;
import com.grydfynd.pos.dto.CreateAssistedBookingRequest;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.PricingRule;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Orchestrates Staff POS & Owner Calendar assisted bookings across
 * WALK_IN, PHONE, WHATSAPP, OWNER_CREATED, and manual EXTERNAL channels.
 * Delegates slot acquisition and GiST enforcement to {@link ReservationAcquisitionService}.
 */
@Service
public class AssistedBookingService {

    private static final String OP_PREFIX = "POS_BOOKING:";

    private final TenantAccessService tenantAccessService;
    private final ReservationAcquisitionService acquisitionService;
    private final OfflinePaymentService offlinePaymentService;
    private final PosQueryService posQueryService;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final IdempotencyService idempotencyService;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AssistedBookingService(
            TenantAccessService tenantAccessService,
            ReservationAcquisitionService acquisitionService,
            OfflinePaymentService offlinePaymentService,
            PosQueryService posQueryService,
            BookingDetailsRepository bookingDetailsRepository,
            IdempotencyService idempotencyService,
            IdempotencyRecordRepository idempotencyRecordRepository,
            UserRepository userRepository,
            ApplicationEventPublisher eventPublisher) {
        this.tenantAccessService = tenantAccessService;
        this.acquisitionService = acquisitionService;
        this.offlinePaymentService = offlinePaymentService;
        this.posQueryService = posQueryService;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.idempotencyService = idempotencyService;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public BookingPriceQuoteResponse getQuote(
            UUID tenantId, UUID actorUserId, BookingPriceQuoteRequest request) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        Ground ground = acquisitionService.loadActiveBookableGround(request.getGroundId());
        tenantAccessService.requireGroundScope(ctx, ground, tenantId);

        BookingSource source = request.getSource() != null ? request.getSource() : BookingSource.WALK_IN;
        boolean allowWalkInInProgress = source == BookingSource.WALK_IN;

        ReservationAcquisitionService.SlotValidationResult eval =
                acquisitionService.evaluateQuote(ground, request.getStartTime(), request.getEndTime(), allowWalkInInProgress);

        PricingRule rule = eval.pricingRule();
        BookingPriceQuoteResponse resp = new BookingPriceQuoteResponse();
        resp.setGroundId(ground.getId());
        resp.setGroundName(ground.getName());
        resp.setVenueId(ground.getVenue().getId());
        resp.setVenueName(ground.getVenue().getName());
        resp.setVenueTimezone(ground.getVenue().getTimezone());
        resp.setStartTime(eval.startTime());
        resp.setEndTime(eval.endTime());
        resp.setDurationMinutes(eval.durationMinutes());
        resp.setRuleBreakdown(List.of(new BookingPriceQuoteResponse.RuleBreakdownItem(
                rule.getId(), rule.getRuleName(), rule.getRuleType().name(), eval.pricePaise()
        )));
        resp.setTotalPricePaise(eval.pricePaise());
        resp.setCurrency("INR");
        resp.setAvailable(eval.available());
        resp.setUnavailableReason(eval.unavailableReason());
        resp.setInProgressWalkInEligible(eval.inProgressWalkInEligible());
        resp.setQuotedAt(Instant.now());
        return resp;
    }

    @Transactional
    public AssistedBookingResponse createAssistedBooking(
            UUID tenantId,
            UUID actorUserId,
            CreateAssistedBookingRequest request,
            String idempotencyKey) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required for assisted bookings");
        }

        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        validateSource(request.getSource(), ctx);

        if (request.getInitialPayment() != null) {
            tenantAccessService.requireOfflinePaymentPermission(ctx);
        }

        String cleanExtPlatform = trimToNull(request.getExternalPlatformName());
        String cleanExtRef = trimToNull(request.getExternalBookingReference());
        String cleanNotes = trimToNull(request.getNotes());
        ResolvedCustomer resolvedCustomer = resolveCustomerInput(request.getCustomer());

        String operation = OP_PREFIX + tenantId;
        String rawFingerprint = buildFingerprint(tenantId, request, resolvedCustomer, cleanExtPlatform, cleanExtRef, cleanNotes);
        String fingerprint = idempotencyService.fingerprint(rawFingerprint);

        Optional<IdempotencyRecord> existing = idempotencyService.findExisting(actorUserId, operation, idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            idempotencyService.validateFingerprint(record, fingerprint);
            if (record.getResultResourceId() != null) {
                BookingDetails existingBooking = bookingDetailsRepository
                        .findByIdWithFullDetails(record.getResultResourceId())
                        .orElseThrow(() -> new ResourceNotFoundException("Idempotent assisted booking not found"));
                return posQueryService.toDetailedResponse(existingBooking, ctx);
            }
        }

        Ground ground = acquisitionService.loadActiveBookableGround(request.getGroundId());
        tenantAccessService.requireGroundScope(ctx, ground, tenantId);

        if (request.getSource() == BookingSource.EXTERNAL) {
            if (cleanExtPlatform == null || cleanExtRef == null) {
                throw new IllegalArgumentException(
                        "externalPlatformName and externalBookingReference are required for EXTERNAL bookings");
            }
            if (bookingDetailsRepository.existsDuplicateExternalReference(tenantId, cleanExtPlatform, cleanExtRef)) {
                throw new DuplicateResourceException(
                        "An external booking with reference '" + cleanExtRef + "' already exists for platform '"
                                + cleanExtPlatform + "' in this facility.");
            }
        }

        BookingDetails savedBooking;
        try {
            savedBooking = acquisitionService.acquireConfirmedReservation(
                    new ReservationAcquisitionService.ConfirmedAcquisitionParams(
                            ground,
                            request.getStartTime(),
                            request.getEndTime(),
                            request.getSource(),
                            resolvedCustomer.registeredUser(),
                            resolvedCustomer.customerName(),
                            resolvedCustomer.customerPhone(),
                            resolvedCustomer.customerEmail(),
                            ctx.user(),
                            cleanNotes,
                            cleanExtPlatform,
                            cleanExtRef,
                            request.getExpectedPricePaise(),
                            idempotencyKey
                    )
            );
            bookingDetailsRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException(
                    "Duplicate external booking reference or constraint violation.");
        }

        if (request.getInitialPayment() != null) {
            CreateAssistedBookingRequest.InitialPaymentInput initPay = request.getInitialPayment();
            offlinePaymentService.recordInitialPaymentInTransaction(
                    savedBooking,
                    ctx.user(),
                    initPay.getMethod(),
                    initPay.getAmountPaise(),
                    initPay.getExternalTransactionRef(),
                    initPay.getNotes(),
                    idempotencyKey
            );
        }

        IdempotencyRecord idem = new IdempotencyRecord();
        idem.setUser(ctx.user());
        idem.setOperation(operation);
        idem.setIdempotencyKey(idempotencyKey);
        idem.setRequestFingerprint(fingerprint);
        idem.setResultResourceId(savedBooking.getId());
        idem.setResponseStatusCode(201);
        idem.setExpiresAt(Instant.now().plusSeconds(24 * 3600L));
        idempotencyRecordRepository.save(idem);

        // Emit AFTER_COMMIT notification (zero customer PII or financial totals included)
        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.BOOKING_CREATED,
                tenantId,
                ground.getVenue().getId(),
                ground.getId(),
                savedBooking.getReservation().getId(),
                savedBooking.getReservation().getStartTime(),
                savedBooking.getReservation().getEndTime()
        ));

        return posQueryService.toDetailedResponse(savedBooking, ctx);
    }

    private void validateSource(BookingSource source, TenantAccessService.PosAccessContext ctx) {
        if (source == null || source == BookingSource.CUSTOMER_APP) {
            throw new IllegalArgumentException(
                    "Assisted booking source must be one of WALK_IN, PHONE, WHATSAPP, OWNER_CREATED, EXTERNAL, STAFF_POS");
        }
        if (source == BookingSource.OWNER_CREATED && !ctx.canCreateOwnerBookings()) {
            throw new AccessDeniedException(
                    "Access denied: Only venue owners or managers can create OWNER_CREATED reservations.");
        }
    }

    private record ResolvedCustomer(
            User registeredUser,
            String customerName,
            String customerPhone,
            String customerEmail
    ) {}

    private ResolvedCustomer resolveCustomerInput(CreateAssistedBookingRequest.CustomerInput input) {
        if (input == null) {
            throw new IllegalArgumentException("Customer information is required");
        }

        if (input.getCustomerId() != null) {
            User reg = userRepository.findById(input.getCustomerId())
                    .filter(u -> u.getDeletedAt() == null && u.getAccountStatus() == AccountStatus.ACTIVE)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Registered customer not found or inactive: " + input.getCustomerId()));

            String name = reg.getFullName();
            String phone = trimToNull(reg.getPhone()) != null ? reg.getPhone() : trimToNull(input.getPhone());
            String email = reg.getEmail();
            return new ResolvedCustomer(reg, name, phone, email);
        }

        // Guest customer path — validate snapshot directly without creating any shadow User
        String cleanName = trimToNull(input.getName());
        String cleanPhone = trimToNull(input.getPhone());
        String cleanEmail = trimToNull(input.getEmail());

        if (cleanName == null || cleanName.length() < 2) {
            throw new IllegalArgumentException("Guest customer name must be at least 2 characters");
        }
        if (cleanPhone == null) {
            throw new IllegalArgumentException("Guest customer phone is required");
        }
        String digits = cleanPhone.replaceAll("[^0-9]", "");
        if (digits.length() < 10 || digits.length() > 15 || !cleanPhone.matches("^[+]?[0-9\\-\\s]{10,20}$")) {
            throw new IllegalArgumentException("Please enter a valid customer phone number (10-15 digits)");
        }
        return new ResolvedCustomer(null, cleanName, cleanPhone, cleanEmail);
    }

    private String buildFingerprint(
            UUID tenantId,
            CreateAssistedBookingRequest request,
            ResolvedCustomer customer,
            String extPlatform,
            String extRef,
            String notes) {
        String payPart = request.getInitialPayment() == null
                ? "NONE"
                : request.getInitialPayment().getMethod() + ":" + request.getInitialPayment().getAmountPaise()
                        + ":" + Optional.ofNullable(trimToNull(request.getInitialPayment().getExternalTransactionRef())).orElse("");
        return tenantId + "|" + request.getGroundId() + "|" + request.getStartTime() + "|" + request.getEndTime()
                + "|" + request.getSource()
                + "|" + (customer.registeredUser() != null ? customer.registeredUser().getId() : "GUEST")
                + "|" + customer.customerName() + "|" + (customer.customerPhone() != null ? customer.customerPhone() : "")
                + "|" + (extPlatform != null ? extPlatform : "") + "|" + (extRef != null ? extRef : "")
                + "|" + (notes != null ? notes : "") + "|" + payPart;
    }

    private String trimToNull(String val) {
        if (val == null) return null;
        String t = val.trim();
        return t.isEmpty() ? null : t;
    }
}

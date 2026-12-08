package com.grydfynd.booking.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.IdempotencyRecord;
import com.grydfynd.booking.exception.IdempotencyConflictException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.IdempotencyRecordRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.venue.entity.Ground;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Creates customer self-service booking holds. Delegates inventory acquisition
 * and PostgreSQL GiST exclusion enforcement to {@link ReservationAcquisitionService}.
 */
@Service
public class BookingHoldService {

    private static final Logger log = LoggerFactory.getLogger(BookingHoldService.class);
    private static final String OPERATION = "BOOKING_HOLD";

    @Value("${grydfynd.booking.hold-duration-minutes:10}")
    private int holdDurationMinutes;

    private final BookingDetailsRepository bookingDetailsRepository;
    private final IdempotencyService idempotencyService;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final UserRepository userRepository;
    private final ReservationAcquisitionService acquisitionService;
    private final ApplicationEventPublisher eventPublisher;

    public BookingHoldService(
            BookingDetailsRepository bookingDetailsRepository,
            IdempotencyService idempotencyService,
            IdempotencyRecordRepository idempotencyRecordRepository,
            UserRepository userRepository,
            ReservationAcquisitionService acquisitionService,
            ApplicationEventPublisher eventPublisher) {
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.idempotencyService = idempotencyService;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.userRepository = userRepository;
        this.acquisitionService = acquisitionService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public BookingDetails createHold(CreateHoldRequest request, UUID actorUserId, String idempotencyKey) {

        String rawFingerprint = actorUserId + "|" + request.getGroundId() + "|"
                + request.getStartTime() + "|" + request.getEndTime();
        String fingerprint = idempotencyService.fingerprint(rawFingerprint);

        Optional<IdempotencyRecord> existing =
                idempotencyService.findExisting(actorUserId, OPERATION, idempotencyKey);

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            idempotencyService.validateFingerprint(record, fingerprint);

            if (record.getResultResourceId() != null) {
                return bookingDetailsRepository.findById(record.getResultResourceId())
                        .orElseThrow(() -> new ResourceNotFoundException("Idempotent booking not found"));
            }
        }

        User user = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Ground ground = acquisitionService.loadActiveBookableGround(request.getGroundId());

        BookingDetails savedBooking = acquisitionService.acquireHeldReservation(
                new ReservationAcquisitionService.HoldAcquisitionParams(
                        ground,
                        request.getStartTime(),
                        request.getEndTime(),
                        user,
                        holdDurationMinutes,
                        idempotencyKey
                )
        );

        IdempotencyRecord idempotencyRecord = new IdempotencyRecord();
        idempotencyRecord.setUser(user);
        idempotencyRecord.setOperation(OPERATION);
        idempotencyRecord.setIdempotencyKey(idempotencyKey);
        idempotencyRecord.setRequestFingerprint(fingerprint);
        idempotencyRecord.setResultResourceId(savedBooking.getId());
        idempotencyRecord.setResponseStatusCode(201);
        idempotencyRecord.setExpiresAt(Instant.now().plusSeconds(24 * 3600L));
        idempotencyRecordRepository.save(idempotencyRecord);

        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.HOLD_CREATED,
                ground.getTenant().getId(),
                ground.getVenue().getId(),
                ground.getId(),
                savedBooking.getReservation().getId(),
                savedBooking.getReservation().getStartTime(),
                savedBooking.getReservation().getEndTime()
        ));

        log.info("Hold created [bookingId={}, groundId={}, start={}, end={}, pricePaise={}]",
                savedBooking.getId(), ground.getId(), request.getStartTime(), request.getEndTime(),
                savedBooking.getPriceSnapshotPaise());

        return savedBooking;
    }
}

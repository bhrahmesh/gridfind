package com.grydfynd.booking.scheduler;

import com.grydfynd.booking.service.ReservationExpiryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled task that periodically expires stale HELD reservations.
 * Interval is configurable; defaults to 15 seconds.
 */
@Component
public class ReservationExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryScheduler.class);

    private final ReservationExpiryService expiryService;

    public ReservationExpiryScheduler(ReservationExpiryService expiryService) {
        this.expiryService = expiryService;
    }

    @Scheduled(fixedDelayString = "${grydfynd.booking.expiry-check-interval-ms:15000}")
    public void runExpirySweep() {
        try {
            expiryService.expireStaleHolds();
        } catch (Exception ex) {
            log.error("Expiry sweep failed: {}", ex.getMessage(), ex);
        }
    }
}

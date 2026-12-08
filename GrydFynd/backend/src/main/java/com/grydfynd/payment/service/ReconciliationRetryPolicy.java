package com.grydfynd.payment.service;

import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.exception.GatewayRejectedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Exponential backoff with jitter and permanent failure classification for reconciliation work.
 */
@Component
public class ReconciliationRetryPolicy {

    private final PaymentProperties properties;

    public ReconciliationRetryPolicy(PaymentProperties properties) {
        this.properties = properties;
    }

    public boolean isPermanentNonRetryable(Throwable ex) {
        if (ex == null) {
            return false;
        }
        return ex instanceof GatewayRejectedException
                || ex instanceof IllegalArgumentException
                || ex instanceof IllegalStateException;
    }

    public Instant computeNextAttemptAt(Instant now, int attemptCount) {
        int initial = Math.max(5, properties.getReconciliationInitialDelaySeconds());
        int maxDelay = Math.max(initial, properties.getReconciliationMaxDelaySeconds());
        int shift = Math.min(Math.max(0, attemptCount - 1), 10);
        long baseSeconds = Math.min((long) maxDelay, (long) initial * (1L << shift));
        long jitterBound = Math.max(1L, baseSeconds / 10L);
        long jitter = ThreadLocalRandom.current().nextLong(0L, jitterBound + 1L);
        long finalSeconds = Math.min((long) maxDelay, baseSeconds + jitter);
        return now.plusSeconds(finalSeconds);
    }
}

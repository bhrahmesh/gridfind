package com.grydfynd.booking.service;

import com.grydfynd.booking.entity.IdempotencyRecord;
import com.grydfynd.booking.exception.IdempotencyConflictException;
import com.grydfynd.booking.repository.IdempotencyRecordRepository;
import com.grydfynd.auth.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent idempotency guard.
 *
 * <p>Algorithm:
 * <ol>
 *   <li>Hash the request body to a fingerprint.</li>
 *   <li>Look up (userId, operation, key) in the DB.</li>
 *   <li>If found and fingerprint matches, return the stored result — caller re-sends the original response.</li>
 *   <li>If found but fingerprint differs, throw {@link IdempotencyConflictException}.</li>
 *   <li>If not found, persist a pending record (no result yet); proceed with the actual operation.</li>
 *   <li>After the operation succeeds, complete the record with the result.</li>
 * </ol>
 */
@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    @Value("${grydfynd.booking.idempotency-ttl-hours:24}")
    private long idempotencyTtlHours;

    private final IdempotencyRecordRepository idempotencyRepository;

    public IdempotencyService(IdempotencyRecordRepository idempotencyRepository) {
        this.idempotencyRepository = idempotencyRepository;
    }

    /**
     * Looks up an existing idempotency record for (userId, operation, key).
     * Returns the record if it exists (caller decides whether to replay or proceed).
     */
    @Transactional(readOnly = true)
    public Optional<IdempotencyRecord> findExisting(UUID userId, String operation, String key) {
        return idempotencyRepository.findByUserIdAndOperationAndKey(userId, operation, key);
    }

    /**
     * Saves a pending idempotency record (before the operation completes).
     * Uses a new transaction so it is committed independently — if the outer
     * transaction rolls back, the record is still persisted to prevent retries
     * from bypassing idempotency.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IdempotencyRecord savePending(User user, String operation, String key,
                                         String fingerprint, UUID resourceId) {
        IdempotencyRecord record = new IdempotencyRecord();
        record.setUser(user);
        record.setOperation(operation);
        record.setIdempotencyKey(key);
        record.setRequestFingerprint(fingerprint);
        record.setResultResourceId(resourceId);
        record.setExpiresAt(Instant.now().plusSeconds(idempotencyTtlHours * 3600));
        return idempotencyRepository.save(record);
    }

    /**
     * Updates an idempotency record with the final response after the operation succeeds.
     */
    @Transactional
    public void complete(UUID recordId, int statusCode, String responseBody, UUID resourceId) {
        idempotencyRepository.findById(recordId).ifPresent(record -> {
            record.setResponseStatusCode(statusCode);
            record.setResponseBody(responseBody);
            record.setResultResourceId(resourceId);
            idempotencyRepository.save(record);
        });
    }

    /**
     * Computes a SHA-256 hex fingerprint of the given input string.
     */
    public String fingerprint(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Validates that the incoming fingerprint matches the stored one.
     * @throws IdempotencyConflictException if fingerprints differ.
     */
    public void validateFingerprint(IdempotencyRecord existing, String incomingFingerprint) {
        if (!existing.getRequestFingerprint().equals(incomingFingerprint)) {
            throw new IdempotencyConflictException(
                "Idempotency-Key already used with a different request body. " +
                "Use a new key to create a different hold.");
        }
    }
}

package com.grydfynd.auth.service;

import com.grydfynd.auth.entity.RefreshSession;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.repository.RefreshSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private final RefreshSessionRepository refreshSessionRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final long refreshTokenValidityDays;

    public RefreshTokenService(
            RefreshSessionRepository refreshSessionRepository,
            @Value("${grydfynd.security.jwt.refresh-token-validity-days:7}") long refreshTokenValidityDays) {
        this.refreshSessionRepository = refreshSessionRepository;
        this.refreshTokenValidityDays = refreshTokenValidityDays;
    }

    public record RotationResult(User user, String newRawToken) {}

    @Transactional
    public String createSession(User user) {
        String rawToken = generateSecureToken();
        String hash = hashToken(rawToken);
        UUID family = UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(refreshTokenValidityDays, ChronoUnit.DAYS);

        RefreshSession session = new RefreshSession(user, hash, family, expiresAt);
        refreshSessionRepository.save(session);
        return rawToken;
    }

    @Transactional
    public RotationResult rotateSession(String rawToken) {
        String hash = hashToken(rawToken);
        Optional<RefreshSession> sessionOpt = refreshSessionRepository.findByTokenHash(hash);

        if (sessionOpt.isEmpty()) {
            throw new BadCredentialsException("Invalid refresh token");
        }

        RefreshSession session = sessionOpt.get();

        // TOKEN REUSE DETECTION: If this token was already revoked, someone is replaying a stolen token!
        if (session.isRevoked()) {
            log.warn("SECURITY ALERT: Refresh token reuse detected for user {} in family {}. Revoking family.",
                    session.getUser().getId(), session.getTokenFamily());
            refreshSessionRepository.revokeAllInFamily(session.getTokenFamily(), Instant.now());
            throw new SecurityException("Refresh token reuse detected. All sessions in this family have been revoked.");
        }

        if (session.isExpired()) {
            session.setRevokedAt(Instant.now());
            refreshSessionRepository.save(session);
            throw new BadCredentialsException("Refresh token has expired. Please log in again.");
        }

        // Atomically revoke current session and issue replacement in same family
        String newRawToken = generateSecureToken();
        String newHash = hashToken(newRawToken);
        Instant now = Instant.now();

        session.setRevokedAt(now);
        session.setReplacedByTokenHash(newHash);
        refreshSessionRepository.save(session);

        Instant newExpiresAt = now.plus(refreshTokenValidityDays, ChronoUnit.DAYS);
        RefreshSession newSession = new RefreshSession(session.getUser(), newHash, session.getTokenFamily(), newExpiresAt);
        refreshSessionRepository.save(newSession);

        return new RotationResult(session.getUser(), newRawToken);
    }

    @Transactional
    public void revokeSession(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        String hash = hashToken(rawToken);
        refreshSessionRepository.findByTokenHash(hash).ifPresent(session -> {
            session.setRevokedAt(Instant.now());
            refreshSessionRepository.save(session);
        });
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        refreshSessionRepository.revokeAllForUser(userId, Instant.now());
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encodedhash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encodedhash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private String generateSecureToken() {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}

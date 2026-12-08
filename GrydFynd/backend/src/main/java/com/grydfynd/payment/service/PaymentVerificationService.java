package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.dto.BookingPaymentStatusResponse;
import com.grydfynd.payment.dto.VerifyPaymentRequest;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
import com.grydfynd.payment.exception.PaymentVerificationException;
import com.grydfynd.payment.gateway.GatewayPaymentDetails;
import com.grydfynd.payment.gateway.GatewayPaymentStatus;
import com.grydfynd.payment.gateway.PaymentGateway;
import com.grydfynd.payment.gateway.PaymentGatewayRegistry;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Verifies checkout callback signatures and cross-checks authoritative payment state
 * via the gateway API outside PostgreSQL locks before calling PaymentOrchestrationService.
 */
@Service
public class PaymentVerificationService {

    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentOrchestrationService orchestrationService;

    public PaymentVerificationService(
            BookingDetailsRepository bookingDetailsRepository,
            PaymentAttemptRepository attemptRepository,
            PaymentGatewayRegistry gatewayRegistry,
            PaymentOrchestrationService orchestrationService) {
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.attemptRepository = attemptRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.orchestrationService = orchestrationService;
    }

    public BookingPaymentStatusResponse verifyCheckoutPayment(VerifyPaymentRequest request, UUID actorUserId) {
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + request.bookingId()));

        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(actorUserId)) {
            throw new AccessDeniedException("Access denied: This booking does not belong to you.");
        }

        PaymentAttempt attempt = resolveAttempt(request);
        if (!attempt.getBooking().getId().equals(booking.getId())) {
            throw new PaymentVerificationException("Payment attempt does not belong to the specified booking.");
        }

        if (attempt.getGatewayOrderId() == null || !attempt.getGatewayOrderId().equals(request.gatewayOrderId().trim())) {
            throw new PaymentVerificationException("Gateway order ID mismatch.");
        }

        PaymentGateway gateway = gatewayRegistry.requireByName(attempt.getGatewayName());

        boolean signatureValid = gateway.verifyCheckoutSignature(
                attempt.getGatewayOrderId(),
                request.gatewayPaymentId().trim(),
                request.gatewaySignature().trim()
        );
        if (!signatureValid) {
            throw new PaymentVerificationException("Invalid checkout payment signature.");
        }

        // Idempotent short-circuit if same captured payment already processed
        if (attempt.getStatus() == PaymentAttemptStatus.CAPTURED
                && request.gatewayPaymentId().trim().equals(attempt.getGatewayPaymentId())) {
            return orchestrationService.getBookingPaymentStatus(booking.getId(), actorUserId);
        }

        // Signature alone is never sufficient; fetch authoritative payment details outside DB tx
        GatewayPaymentDetails details = gateway.fetchPayment(request.gatewayPaymentId().trim());

        if (details.gatewayOrderId() == null || !details.gatewayOrderId().equals(attempt.getGatewayOrderId())) {
            throw new PaymentVerificationException("Gateway payment order association mismatch.");
        }
        if (details.amountPaise() != attempt.getAmountPaise()) {
            throw new PaymentVerificationException(
                    "Authoritative gateway amount (" + details.amountPaise()
                            + ") does not match expected attempt amount (" + attempt.getAmountPaise() + ").");
        }
        if (!attempt.getCurrency().equalsIgnoreCase(details.currency())) {
            throw new PaymentVerificationException(
                    "Authoritative gateway currency (" + details.currency()
                            + ") does not match expected currency (" + attempt.getCurrency() + ").");
        }

        if (details.status() == GatewayPaymentStatus.CAPTURED) {
            orchestrationService.recordCapturedPayment(
                    attempt.getId(),
                    details,
                    request.gatewaySignature().trim(),
                    ActorType.USER,
                    actorUserId,
                    "CHECKOUT_CALLBACK"
            );
        } else {
            orchestrationService.recordNonCapturedOutcome(
                    attempt.getId(),
                    details,
                    "Payment status reported as " + details.status() + " (awaiting capture or failed)"
            );
        }

        return orchestrationService.getBookingPaymentStatus(booking.getId(), actorUserId);
    }

    private PaymentAttempt resolveAttempt(VerifyPaymentRequest request) {
        if (request.attemptId() != null) {
            return attemptRepository.findById(request.attemptId())
                    .orElseThrow(() -> new ResourceNotFoundException("Payment attempt not found: " + request.attemptId()));
        }
        return attemptRepository.findByGatewayNameAndGatewayOrderId("RAZORPAY", request.gatewayOrderId().trim())
                .or(() -> attemptRepository.findByGatewayNameAndGatewayOrderId("SIMULATED_DEV", request.gatewayOrderId().trim()))
                .orElseThrow(() -> new PaymentVerificationException(
                        "No payment attempt associated with order: " + request.gatewayOrderId()));
    }
}

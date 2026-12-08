package com.grydfynd.payment.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.payment.dto.PaymentRecordResponse;
import com.grydfynd.payment.dto.RecordOfflinePaymentRequest;
import com.grydfynd.payment.service.OfflinePaymentService;
import com.grydfynd.pos.dto.AssistedBookingResponse;
import com.grydfynd.pos.service.PosQueryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/pos/bookings/{bookingId}/payments")
public class OfflinePaymentController {

    private final OfflinePaymentService offlinePaymentService;
    private final PosQueryService posQueryService;

    public OfflinePaymentController(
            OfflinePaymentService offlinePaymentService,
            PosQueryService posQueryService) {
        this.offlinePaymentService = offlinePaymentService;
        this.posQueryService = posQueryService;
    }

    @PostMapping
    public ResponseEntity<AssistedBookingResponse> recordOfflinePayment(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @Valid @RequestBody RecordOfflinePaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = true) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {
        UUID updatedBookingId = offlinePaymentService.recordAdditionalPayment(
                tenantId, bookingId, principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(posQueryService.getBookingDetail(tenantId, updatedBookingId, principal.getId()));
    }

    @GetMapping
    public ResponseEntity<List<PaymentRecordResponse>> listPayments(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(offlinePaymentService.listPaymentsForBooking(tenantId, bookingId, principal.getId()));
    }
}

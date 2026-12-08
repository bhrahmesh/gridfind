package com.grydfynd.payment.dto;

import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.RefundReason;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record RecordOfflineRefundRequest(
        @NotNull UUID bookingId,
        @NotNull UUID paymentRecordId,
        @Min(1) int amountPaise,
        @NotNull PaymentMethod method,
        RefundReason reason,
        @Size(max = 100) String externalTransactionRef,
        Instant paidAt,
        @Size(max = 1000) String notes
) {}

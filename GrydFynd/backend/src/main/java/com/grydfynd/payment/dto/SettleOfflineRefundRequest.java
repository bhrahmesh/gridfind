package com.grydfynd.payment.dto;

import com.grydfynd.payment.enums.PaymentMethod;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record SettleOfflineRefundRequest(
        PaymentMethod method,
        @Size(max = 100) String externalTransactionRef,
        Instant paidAt,
        @Size(max = 1000) String notes
) {}

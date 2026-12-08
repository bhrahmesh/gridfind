package com.grydfynd.payment.dto;

import com.grydfynd.payment.enums.RefundReason;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateGatewayRefundRequest(
        @NotNull UUID bookingId,
        @NotNull UUID paymentRecordId,
        @Min(1) int amountPaise,
        RefundReason reason,
        @Size(max = 1000) String notes,
        Boolean dispatchImmediately
) {}

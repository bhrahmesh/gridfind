package com.grydfynd.payment.dto;

import com.grydfynd.payment.enums.PaymentCorrectionType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecordPaymentCorrectionRequest(
        @NotNull PaymentCorrectionType correctionType,
        @Min(1) int correctionDeltaPaise,
        @NotBlank @Size(max = 1000) String reason
) {}

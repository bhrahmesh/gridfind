package com.grydfynd.payment.dto;

import jakarta.validation.constraints.Size;

public record RetryRefundRequest(
        @Size(max = 1000) String notes,
        Boolean dispatchImmediately
) {}

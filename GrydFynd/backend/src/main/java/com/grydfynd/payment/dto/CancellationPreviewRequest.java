package com.grydfynd.payment.dto;

import com.grydfynd.booking.enums.CancellationReasonCode;

public record CancellationPreviewRequest(
        CancellationReasonCode reasonCode
) {}

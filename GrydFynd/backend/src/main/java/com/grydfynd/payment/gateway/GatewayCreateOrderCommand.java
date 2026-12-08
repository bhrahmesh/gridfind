package com.grydfynd.payment.gateway;

import java.util.Map;
import java.util.UUID;

public record GatewayCreateOrderCommand(
        UUID attemptId,
        UUID bookingId,
        String bookingReference,
        int amountPaise,
        String currency,
        Map<String, String> notes
) {}

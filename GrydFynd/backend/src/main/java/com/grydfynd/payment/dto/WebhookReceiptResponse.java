package com.grydfynd.payment.dto;

public record WebhookReceiptResponse(
        boolean accepted,
        boolean duplicate,
        String status,
        String message
) {}

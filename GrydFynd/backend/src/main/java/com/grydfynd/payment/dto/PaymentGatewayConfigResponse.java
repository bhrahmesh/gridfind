package com.grydfynd.payment.dto;

public record PaymentGatewayConfigResponse(
        boolean onlinePaymentAvailable,
        String mode,
        boolean simulated,
        String gatewayName,
        String checkoutKey,
        String message
) {}

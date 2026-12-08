package com.grydfynd.payment.exception;

public class GatewayRejectedException extends RuntimeException {
    public GatewayRejectedException(String message) {
        super(message);
    }

    public GatewayRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}

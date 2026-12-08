package com.grydfynd.payment.gateway;

import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.enums.GatewayType;
import com.grydfynd.payment.exception.GatewayUnavailableException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Resolves the active online payment gateway cleanly without ever falling back to
 * simulated mode in production or silently fabricating Razorpay records.
 */
@Component
public class PaymentGatewayRegistry {

    private final PaymentProperties properties;
    private final RazorpayPaymentGateway razorpayGateway;
    private final SimulatedPaymentGateway simulatedGateway;

    public PaymentGatewayRegistry(
            PaymentProperties properties,
            RazorpayPaymentGateway razorpayGateway,
            ObjectProvider<SimulatedPaymentGateway> simulatedGatewayProvider) {
        this.properties = properties;
        this.razorpayGateway = razorpayGateway;
        this.simulatedGateway = simulatedGatewayProvider.getIfAvailable();
    }

    public Optional<PaymentGateway> findActiveCheckoutGateway() {
        if (properties.isGatewayEnabled() && razorpayGateway.isAvailable()) {
            return Optional.of(razorpayGateway);
        }
        if (properties.isSimulatedGatewayEnabled() && simulatedGateway != null && simulatedGateway.isAvailable()) {
            return Optional.of(simulatedGateway);
        }
        return Optional.empty();
    }

    public PaymentGateway requireActiveCheckoutGateway() {
        return findActiveCheckoutGateway()
                .orElseThrow(() -> new GatewayUnavailableException(
                        "Online payment gateway is currently disabled."));
    }

    public Optional<PaymentGateway> findByName(String gatewayName) {
        if (GatewayType.RAZORPAY.name().equalsIgnoreCase(gatewayName)) {
            return Optional.of(razorpayGateway);
        }
        if (GatewayType.SIMULATED_DEV.name().equalsIgnoreCase(gatewayName)
                && simulatedGateway != null
                && simulatedGateway.isAvailable()) {
            return Optional.of(simulatedGateway);
        }
        return Optional.empty();
    }

    public PaymentGateway requireByName(String gatewayName) {
        return findByName(gatewayName)
                .orElseThrow(() -> new GatewayUnavailableException(
                        "Payment gateway '" + gatewayName + "' is unavailable."));
    }

    public RazorpayPaymentGateway getRazorpayGateway() {
        return razorpayGateway;
    }

    public Optional<SimulatedPaymentGateway> getSimulatedGateway() {
        if (simulatedGateway != null && simulatedGateway.isAvailable()) {
            return Optional.of(simulatedGateway);
        }
        return Optional.empty();
    }
}

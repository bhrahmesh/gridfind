package com.grydfynd.payment.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;

@Configuration
@ConfigurationProperties(prefix = "grydfynd.payment")
public class PaymentProperties {

    private final Environment environment;

    private boolean gatewayEnabled = false;
    private boolean simulatedGatewayEnabled = false;
    private boolean productionRefundEnabled = false;
    private int maxPaymentPendingExtensionMinutes = 5;
    private int paymentOrderValidityMinutes = 5;
    private int unresolvedRecoveryIntervalMs = 30000;
    private int webhookRetryDelaySeconds = 15;
    private int webhookMaxRetries = 5;
    private int refundDispatchBatchSize = 25;
    private int reconciliationBatchSize = 25;
    private int reconciliationLeaseSeconds = 60;
    private int reconciliationInitialDelaySeconds = 30;
    private int reconciliationMaxDelaySeconds = 900;
    private int reconciliationMaxAttempts = 10;
    private Razorpay razorpay = new Razorpay();

    public PaymentProperties(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validateConfiguration() {
        boolean prodProfile = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));

        if (prodProfile && simulatedGatewayEnabled) {
            throw new IllegalStateException(
                    "Simulated payment gateway is strictly forbidden when production profile is active.");
        }

        if (maxPaymentPendingExtensionMinutes < 0 || maxPaymentPendingExtensionMinutes > 15) {
            throw new IllegalStateException(
                    "max-payment-pending-extension-minutes must be between 0 and 15.");
        }

        if (prodProfile && !gatewayEnabled && productionRefundEnabled) {
            throw new IllegalStateException(
                    "Production refund execution requires gateway to be enabled.");
        }
        if (gatewayEnabled) {
            if (isBlank(razorpay.getKeyId()) || isBlank(razorpay.getKeySecret()) || isBlank(razorpay.getWebhookSecret())) {
                throw new IllegalStateException(
                        "Online payment gateway is enabled, but Razorpay credentials (key-id, key-secret, webhook-secret) are incomplete.");
            }
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public boolean isGatewayEnabled() { return gatewayEnabled; }
    public void setGatewayEnabled(boolean gatewayEnabled) { this.gatewayEnabled = gatewayEnabled; }
    public boolean isSimulatedGatewayEnabled() { return simulatedGatewayEnabled; }
    public void setSimulatedGatewayEnabled(boolean simulatedGatewayEnabled) { this.simulatedGatewayEnabled = simulatedGatewayEnabled; }
    public boolean isProductionRefundEnabled() { return productionRefundEnabled; }
    public void setProductionRefundEnabled(boolean productionRefundEnabled) { this.productionRefundEnabled = productionRefundEnabled; }
    public int getRefundDispatchBatchSize() { return refundDispatchBatchSize; }
    public void setRefundDispatchBatchSize(int refundDispatchBatchSize) { this.refundDispatchBatchSize = refundDispatchBatchSize; }
    public int getReconciliationBatchSize() { return reconciliationBatchSize; }
    public void setReconciliationBatchSize(int reconciliationBatchSize) { this.reconciliationBatchSize = reconciliationBatchSize; }
    public int getReconciliationLeaseSeconds() { return reconciliationLeaseSeconds; }
    public void setReconciliationLeaseSeconds(int reconciliationLeaseSeconds) { this.reconciliationLeaseSeconds = reconciliationLeaseSeconds; }
    public int getReconciliationInitialDelaySeconds() { return reconciliationInitialDelaySeconds; }
    public void setReconciliationInitialDelaySeconds(int reconciliationInitialDelaySeconds) { this.reconciliationInitialDelaySeconds = reconciliationInitialDelaySeconds; }
    public int getReconciliationMaxDelaySeconds() { return reconciliationMaxDelaySeconds; }
    public void setReconciliationMaxDelaySeconds(int reconciliationMaxDelaySeconds) { this.reconciliationMaxDelaySeconds = reconciliationMaxDelaySeconds; }
    public int getReconciliationMaxAttempts() { return reconciliationMaxAttempts; }
    public void setReconciliationMaxAttempts(int reconciliationMaxAttempts) { this.reconciliationMaxAttempts = reconciliationMaxAttempts; }
    public int getMaxPaymentPendingExtensionMinutes() { return maxPaymentPendingExtensionMinutes; }
    public void setMaxPaymentPendingExtensionMinutes(int maxPaymentPendingExtensionMinutes) { this.maxPaymentPendingExtensionMinutes = maxPaymentPendingExtensionMinutes; }
    public int getPaymentOrderValidityMinutes() { return paymentOrderValidityMinutes; }
    public void setPaymentOrderValidityMinutes(int paymentOrderValidityMinutes) { this.paymentOrderValidityMinutes = paymentOrderValidityMinutes; }
    public int getUnresolvedRecoveryIntervalMs() { return unresolvedRecoveryIntervalMs; }
    public void setUnresolvedRecoveryIntervalMs(int unresolvedRecoveryIntervalMs) { this.unresolvedRecoveryIntervalMs = unresolvedRecoveryIntervalMs; }
    public int getWebhookRetryDelaySeconds() { return webhookRetryDelaySeconds; }
    public void setWebhookRetryDelaySeconds(int webhookRetryDelaySeconds) { this.webhookRetryDelaySeconds = webhookRetryDelaySeconds; }
    public int getWebhookMaxRetries() { return webhookMaxRetries; }
    public void setWebhookMaxRetries(int webhookMaxRetries) { this.webhookMaxRetries = webhookMaxRetries; }
    public Razorpay getRazorpay() { return razorpay; }
    public void setRazorpay(Razorpay razorpay) { this.razorpay = razorpay; }

    public static class Razorpay {
        private boolean testMode = true;
        private String baseUrl = "https://api.razorpay.com/v1";
        private String keyId = "";
        private String keySecret = "";
        private String webhookSecret = "";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;

        public boolean isTestMode() { return testMode; }
        public void setTestMode(boolean testMode) { this.testMode = testMode; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getKeyId() { return keyId; }
        public void setKeyId(String keyId) { this.keyId = keyId; }
        public String getKeySecret() { return keySecret; }
        public void setKeySecret(String keySecret) { this.keySecret = keySecret; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    }
}

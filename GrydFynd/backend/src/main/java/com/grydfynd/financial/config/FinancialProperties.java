package com.grydfynd.financial.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;

@Configuration
@ConfigurationProperties(prefix = "grydfynd.financial")
public class FinancialProperties {

    private final Environment environment;

    private boolean productionCommissionEnabled = false;
    private boolean taxInvoicingEnabled = false;
    private boolean payoutExecutionEnabled = false;
    private int defaultTestCommissionBps = 300;
    private String documentStorageDir = "./data/financial-documents";
    private int postingBatchSize = 25;
    private int postingLeaseSeconds = 60;
    private int postingMaxAttempts = 10;
    private int documentBatchSize = 20;
    private int documentLeaseSeconds = 60;
    private int documentMaxAttempts = 5;
    private int workerIntervalMs = 30000;

    public FinancialProperties(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validate() {
        boolean prodProfile = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (prodProfile && payoutExecutionEnabled) {
            throw new IllegalStateException("Actual payout execution cannot be enabled without approved payout gateway module.");
        }
        if (defaultTestCommissionBps < 0 || defaultTestCommissionBps > 10000) {
            throw new IllegalStateException("defaultTestCommissionBps must be between 0 and 10000.");
        }
    }

    public boolean isDevOrTestProfile() {
        return Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("dev") || p.equalsIgnoreCase("test"));
    }

    public boolean isCommissionActiveForRuntime() {
        return productionCommissionEnabled || isDevOrTestProfile();
    }

    public boolean isProductionCommissionEnabled() { return productionCommissionEnabled; }
    public void setProductionCommissionEnabled(boolean productionCommissionEnabled) { this.productionCommissionEnabled = productionCommissionEnabled; }
    public boolean isTaxInvoicingEnabled() { return taxInvoicingEnabled; }
    public void setTaxInvoicingEnabled(boolean taxInvoicingEnabled) { this.taxInvoicingEnabled = taxInvoicingEnabled; }
    public boolean isPayoutExecutionEnabled() { return payoutExecutionEnabled; }
    public void setPayoutExecutionEnabled(boolean payoutExecutionEnabled) { this.payoutExecutionEnabled = payoutExecutionEnabled; }
    public int getDefaultTestCommissionBps() { return defaultTestCommissionBps; }
    public void setDefaultTestCommissionBps(int defaultTestCommissionBps) { this.defaultTestCommissionBps = defaultTestCommissionBps; }
    public String getDocumentStorageDir() { return documentStorageDir; }
    public void setDocumentStorageDir(String documentStorageDir) { this.documentStorageDir = documentStorageDir; }
    public int getPostingBatchSize() { return postingBatchSize; }
    public void setPostingBatchSize(int postingBatchSize) { this.postingBatchSize = postingBatchSize; }
    public int getPostingLeaseSeconds() { return postingLeaseSeconds; }
    public void setPostingLeaseSeconds(int postingLeaseSeconds) { this.postingLeaseSeconds = postingLeaseSeconds; }
    public int getPostingMaxAttempts() { return postingMaxAttempts; }
    public void setPostingMaxAttempts(int postingMaxAttempts) { this.postingMaxAttempts = postingMaxAttempts; }
    public int getDocumentBatchSize() { return documentBatchSize; }
    public void setDocumentBatchSize(int documentBatchSize) { this.documentBatchSize = documentBatchSize; }
    public int getDocumentLeaseSeconds() { return documentLeaseSeconds; }
    public void setDocumentLeaseSeconds(int documentLeaseSeconds) { this.documentLeaseSeconds = documentLeaseSeconds; }
    public int getDocumentMaxAttempts() { return documentMaxAttempts; }
    public void setDocumentMaxAttempts(int documentMaxAttempts) { this.documentMaxAttempts = documentMaxAttempts; }
    public int getWorkerIntervalMs() { return workerIntervalMs; }
    public void setWorkerIntervalMs(int workerIntervalMs) { this.workerIntervalMs = workerIntervalMs; }
}

package com.grydfynd.financial.documents.enums;

public enum FinancialDocumentType {
    PAYMENT_RECEIPT("RCPT"),
    REFUND_RECEIPT("RFND"),
    COMMISSION_STATEMENT("COMM"),
    SETTLEMENT_STATEMENT("STLM"),
    ADVANCE_RECEIPT("ADVR"),
    TAX_INVOICE("INV"),
    CREDIT_NOTE("CRN");

    private final String numberCode;

    FinancialDocumentType(String numberCode) {
        this.numberCode = numberCode;
    }

    public String getNumberCode() { return numberCode; }
}

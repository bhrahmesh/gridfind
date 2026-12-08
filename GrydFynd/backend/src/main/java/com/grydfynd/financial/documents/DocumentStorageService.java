package com.grydfynd.financial.documents;

public interface DocumentStorageService {

    String storePdf(String storageKey, byte[] pdfBytes);

    byte[] loadPdf(String storageKey);

    boolean exists(String storageKey);
}

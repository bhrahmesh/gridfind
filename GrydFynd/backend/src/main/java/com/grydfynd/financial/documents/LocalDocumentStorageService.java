package com.grydfynd.financial.documents;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.config.FinancialProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;

@Service
public class LocalDocumentStorageService implements DocumentStorageService {

    private final Path rootDir;

    public LocalDocumentStorageService(FinancialProperties properties) {
        this.rootDir = Paths.get(properties.getDocumentStorageDir()).toAbsolutePath().normalize();
    }

    @Override
    public String storePdf(String storageKey, byte[] pdfBytes) {
        Path target = resolveSafe(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Path tmp = Files.createTempFile(target.getParent(), "doc-", ".tmp");
            try {
                Files.write(tmp, pdfBytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            return storageKey;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist generated PDF document: " + ex.getMessage(), ex);
        }
    }

    @Override
    public byte[] loadPdf(String storageKey) {
        Path target = resolveSafe(storageKey);
        if (!Files.exists(target)) {
            throw new ResourceNotFoundException("Generated PDF file not found in protected storage.");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read stored PDF document: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean exists(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return false;
        }
        return Files.exists(resolveSafe(storageKey));
    }

    private Path resolveSafe(String storageKey) {
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new SecurityException("Invalid document storage key path.");
        }
        return resolved;
    }
}

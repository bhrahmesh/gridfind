package com.grydfynd.financial.documents;

import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import com.grydfynd.financial.documents.repository.FinancialDocumentSequenceRepository;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

@Service
public class DocumentNumberService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final FinancialDocumentSequenceRepository sequenceRepository;

    public DocumentNumberService(FinancialDocumentSequenceRepository sequenceRepository) {
        this.sequenceRepository = sequenceRepository;
    }

    @Transactional
    public String allocateNextNumber(Tenant tenant, FinancialDocumentType docType, Instant issuedAt) {
        String periodKey = String.valueOf((issuedAt != null ? issuedAt : Instant.now()).atZone(IST).getYear());
        String tenantCode = deriveTenantCode(tenant);
        long seq = sequenceRepository.incrementAndGetSequence(
                tenant.getId(),
                tenantCode,
                docType.name(),
                periodKey
        );
        return String.format("GF-%s-%s-%s-%06d", tenantCode, docType.getNumberCode(), periodKey, seq);
    }

    public static String deriveTenantCode(Tenant tenant) {
        String raw = tenant.getBusinessName() != null ? tenant.getBusinessName() : "TEN";
        String cleaned = raw.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        String prefix = cleaned.length() >= 4 ? cleaned.substring(0, 4)
                : (cleaned + "TENT").substring(0, 4);
        String uid = tenant.getId().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return prefix + uid;
    }
}

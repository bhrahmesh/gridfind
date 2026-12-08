package com.grydfynd.financial.documents;

import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.entity.FinancialDocumentJob;
import com.grydfynd.financial.documents.enums.DocumentJobStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.repository.FinancialDocumentJobRepository;
import com.grydfynd.financial.documents.repository.FinancialDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class DocumentGenerationWorker {

    private static final Logger log = LoggerFactory.getLogger(DocumentGenerationWorker.class);

    private final TransactionTemplate txTemplate;
    private final FinancialDocumentJobRepository jobRepository;
    private final FinancialDocumentRepository documentRepository;
    private final PdfGenerationService pdfGenerationService;
    private final DocumentStorageService storageService;
    private final FinancialProperties properties;
    private final FinancialAuditService auditService;
    private final AtomicBoolean failNextJobOnce = new AtomicBoolean(false);
    private final String workerId = "doc-worker-" + UUID.randomUUID().toString().substring(0, 6);

    public DocumentGenerationWorker(
            PlatformTransactionManager transactionManager,
            FinancialDocumentJobRepository jobRepository,
            FinancialDocumentRepository documentRepository,
            PdfGenerationService pdfGenerationService,
            DocumentStorageService storageService,
            FinancialProperties properties,
            FinancialAuditService auditService) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.txTemplate.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.jobRepository = jobRepository;
        this.documentRepository = documentRepository;
        this.pdfGenerationService = pdfGenerationService;
        this.storageService = storageService;
        this.properties = properties;
        this.auditService = auditService;
    }

    public void simulateNextFailureOnce() {
        failNextJobOnce.set(true);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJobEnqueued(DocumentGenerationService.DocumentJobEnqueuedEvent event) {
        try {
            processSingleJob(event.jobId());
        } catch (Exception ex) {
            log.warn("Post-commit PDF generation failed for job {}: {}", event.jobId(), ex.getMessage());
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        try {
            processBatch();
        } catch (Exception ex) {
            log.warn("Startup PDF worker recovery error: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${grydfynd.financial.worker-interval-ms:30000}")
    public void scheduledCycle() {
        processBatch();
    }

    public int processBatch() {
        Instant now = Instant.now();
        List<UUID> claimedJobIds = txTemplate.execute(status -> {
            List<UUID> ids = jobRepository.findClaimableIdsForUpdate(now, Math.max(1, properties.getDocumentBatchSize()));
            List<UUID> result = new ArrayList<>(ids.size());
            for (UUID id : ids) {
                jobRepository.findByIdForUpdate(id).ifPresent(job -> {
                    job.setStatus(DocumentJobStatus.PROCESSING);
                    job.setAttemptCount(job.getAttemptCount() + 1);
                    job.setLeaseOwner(workerId);
                    job.setClaimToken(UUID.randomUUID());
                    job.setLeaseExpiresAt(now.plusSeconds(Math.max(15, properties.getDocumentLeaseSeconds())));
                    job.setUpdatedAt(now);
                    jobRepository.save(job);
                    result.add(job.getId());
                });
            }
            return result;
        });

        if (claimedJobIds == null || claimedJobIds.isEmpty()) {
            return 0;
        }
        int ok = 0;
        for (UUID jobId : claimedJobIds) {
            if (executeClaimedJob(jobId)) {
                ok++;
            }
        }
        return ok;
    }

    public boolean processSingleJob(UUID jobId) {
        Instant now = Instant.now();
        UUID claimToken = txTemplate.execute(status -> {
            Optional<FinancialDocumentJob> opt = jobRepository.findByIdForUpdate(jobId);
            if (opt.isEmpty()) return null;
            FinancialDocumentJob job = opt.get();
            if (job.getStatus() == DocumentJobStatus.COMPLETED) return null;
            if (job.getStatus() == DocumentJobStatus.PROCESSING
                    && job.getLeaseExpiresAt() != null
                    && job.getLeaseExpiresAt().isAfter(now)) {
                return null;
            }
            UUID token = UUID.randomUUID();
            job.setStatus(DocumentJobStatus.PROCESSING);
            job.setAttemptCount(job.getAttemptCount() + 1);
            job.setLeaseOwner(workerId);
            job.setClaimToken(token);
            job.setLeaseExpiresAt(now.plusSeconds(Math.max(15, properties.getDocumentLeaseSeconds())));
            job.setUpdatedAt(now);
            jobRepository.save(job);
            return token;
        });

        if (claimToken == null) {
            return false;
        }
        return executeClaimedJob(jobId);
    }

    private boolean executeClaimedJob(UUID jobId) {
        try {
            FinancialDocument doc = txTemplate.execute(status -> {
                FinancialDocumentJob job = jobRepository.findById(jobId).orElseThrow();
                FinancialDocument d = documentRepository.findByIdWithDetails(job.getFinancialDocument().getId()).orElseThrow();
                d.setDocumentStatus(FinancialDocumentStatus.GENERATING);
                d.setUpdatedAt(Instant.now());
                return documentRepository.save(d);
            });
            if (doc == null) return false;

            if (failNextJobOnce.compareAndSet(true, false)) {
                throw new IllegalStateException("Simulated PDF rendering failure for durable recovery verification.");
            }

            // Render & store outside long DB write transaction
            byte[] pdfBytes = pdfGenerationService.renderDocumentPdf(doc);
            String storageKey = doc.getTenant().getId() + "/" + doc.getDocumentNumber() + ".pdf";
            String storedRef = storageService.storePdf(storageKey, pdfBytes);
            String sha256 = sha256Hex(pdfBytes);

            txTemplate.executeWithoutResult(status -> {
                FinancialDocumentJob job = jobRepository.findByIdForUpdate(jobId).orElseThrow();
                FinancialDocument d = documentRepository.findById(doc.getId()).orElseThrow();
                Instant done = Instant.now();

                d.setDocumentStatus(FinancialDocumentStatus.GENERATED);
                d.setStorageReference(storedRef);
                d.setContentChecksum(sha256);
                d.setFileSizeBytes((long) pdfBytes.length);
                d.setGeneratedAt(done);
                d.setUpdatedAt(done);
                documentRepository.save(d);

                job.setStatus(DocumentJobStatus.COMPLETED);
                job.setClaimToken(null);
                job.setLeaseOwner(null);
                job.setLeaseExpiresAt(null);
                job.setLastErrorMessage(null);
                job.setCompletedAt(done);
                job.setUpdatedAt(done);
                jobRepository.save(job);
            });
            return true;
        } catch (Exception ex) {
            txTemplate.executeWithoutResult(status -> {
                FinancialDocumentJob job = jobRepository.findByIdForUpdate(jobId).orElse(null);
                if (job == null) return;
                FinancialDocument d = documentRepository.findById(job.getFinancialDocument().getId()).orElse(null);
                Instant now = Instant.now();
                boolean exhausted = job.getAttemptCount() >= job.getMaxAttempts();

                if (d != null) {
                    d.setDocumentStatus(FinancialDocumentStatus.FAILED);
                    d.setUpdatedAt(now);
                    documentRepository.save(d);
                }
                job.setStatus(exhausted ? DocumentJobStatus.MANUAL_REVIEW : DocumentJobStatus.FAILED);
                job.setNextAttemptAt(now.plusSeconds(15L * Math.max(1, job.getAttemptCount())));
                job.setClaimToken(null);
                job.setLeaseOwner(null);
                job.setLeaseExpiresAt(null);
                job.setLastErrorMessage(ex.getMessage());
                job.setUpdatedAt(now);
                jobRepository.save(job);

                auditService.record(
                        job.getTenant(),
                        "FINANCIAL_DOCUMENT",
                        job.getFinancialDocument().getId(),
                        "FINANCIAL_DOCUMENT_FAILED",
                        null,
                        ActorType.SYSTEM,
                        null,
                        null,
                        Map.of("error", ex.getMessage() != null ? ex.getMessage() : "PDF failure", "attempt", job.getAttemptCount()),
                        null
                );
            });
            return false;
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}

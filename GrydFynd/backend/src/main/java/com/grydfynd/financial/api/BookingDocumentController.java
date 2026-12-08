package com.grydfynd.financial.api;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.documents.DocumentStorageService;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import com.grydfynd.financial.documents.repository.FinancialDocumentRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BookingDocumentController {

    private final BookingDetailsRepository bookingRepository;
    private final FinancialDocumentRepository documentRepository;
    private final DocumentStorageService storageService;
    private final TenantAccessService tenantAccessService;

    public BookingDocumentController(
            BookingDetailsRepository bookingRepository,
            FinancialDocumentRepository documentRepository,
            DocumentStorageService storageService,
            TenantAccessService tenantAccessService) {
        this.bookingRepository = bookingRepository;
        this.documentRepository = documentRepository;
        this.storageService = storageService;
        this.tenantAccessService = tenantAccessService;
    }

    @GetMapping("/bookings/{bookingId}/documents")
    @Transactional(readOnly = true)
    public ResponseEntity<List<FinancialDtos.FinancialDocumentDto>> getBookingDocuments(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {

        BookingDetails booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        boolean isCustomerOwner = booking.getCustomer() != null && booking.getCustomer().getId().equals(principal.getId());
        if (!isCustomerOwner) {
            tenantAccessService.requireRefundReadAccess(principal.getId(), booking.getTenant().getId());
        }

        List<FinancialDocument> docs = documentRepository.findAllByBookingIdOrderByIssuedAtAsc(bookingId);
        List<FinancialDtos.FinancialDocumentDto> filtered = docs.stream()
                .filter(d -> !isCustomerOwner || isCustomerVisibleDocType(d.getDocumentType()))
                .map(FinancialDtos::toDocumentDto)
                .toList();
        return ResponseEntity.ok(filtered);
    }

    @GetMapping("/documents/{documentId}")
    @Transactional(readOnly = true)
    public ResponseEntity<FinancialDtos.FinancialDocumentDto> getDocument(
            @PathVariable UUID documentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        FinancialDocument doc = authorizeDocumentAccess(documentId, principal.getId());
        return ResponseEntity.ok(FinancialDtos.toDocumentDto(doc));
    }

    @GetMapping("/documents/{documentId}/download")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> downloadDocument(
            @PathVariable UUID documentId,
            @AuthenticationPrincipal UserPrincipal principal) {

        FinancialDocument doc = authorizeDocumentAccess(documentId, principal.getId());
        if (doc.getDocumentStatus() != FinancialDocumentStatus.GENERATED || doc.getStorageReference() == null) {
            throw new IllegalStateException(
                    "Document PDF is not yet ready for download (status=" + doc.getDocumentStatus() + ").");
        }

        byte[] pdfBytes = storageService.loadPdf(doc.getStorageReference());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("attachment", doc.getDocumentNumber() + ".pdf");
        if (doc.getContentChecksum() != null) {
            headers.set("X-Document-Checksum-SHA256", doc.getContentChecksum());
        }
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }

    private FinancialDocument authorizeDocumentAccess(UUID documentId, UUID actorUserId) {
        FinancialDocument doc = documentRepository.findByIdWithDetails(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Financial document not found: " + documentId));

        boolean isCustomerOwner = doc.getBooking() != null
                && doc.getBooking().getCustomer() != null
                && doc.getBooking().getCustomer().getId().equals(actorUserId);

        if (isCustomerOwner && isCustomerVisibleDocType(doc.getDocumentType())) {
            return doc;
        }

        if (isCustomerVisibleDocType(doc.getDocumentType())) {
            tenantAccessService.requireRefundReadAccess(actorUserId, doc.getTenant().getId());
            return doc;
        }

        try {
            tenantAccessService.requireDiscretionaryOrCorrectionAccess(actorUserId, doc.getTenant().getId());
            return doc;
        } catch (AccessDeniedException ex) {
            throw new AccessDeniedException("Access denied: Not authorized to access document " + doc.getDocumentNumber());
        }
    }

    private static boolean isCustomerVisibleDocType(FinancialDocumentType type) {
        return type == FinancialDocumentType.PAYMENT_RECEIPT
                || type == FinancialDocumentType.REFUND_RECEIPT
                || type == FinancialDocumentType.ADVANCE_RECEIPT;
    }
}

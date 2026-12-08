package com.grydfynd.payment.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.service.CancellationPolicyService;
import com.grydfynd.payment.enums.CancellationCalculationBasis;
import com.grydfynd.payment.enums.RefundAllocationStrategy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/cancellation-policy")
public class CancellationPolicyController {

    private final CancellationPolicyService policyService;

    public CancellationPolicyController(CancellationPolicyService policyService) {
        this.policyService = policyService;
    }

    public record UpdateCancellationPolicyRequest(
            String policyName,
            @Min(1) int tier1MinHours,
            @Min(0) @Max(10000) int tier1RefundBps,
            @Min(0) int tier2MinHours,
            @Min(0) @Max(10000) int tier2RefundBps,
            @Min(0) @Max(10000) int tier3RefundBps,
            @Min(0) @Max(10000) Integer venueForcedRefundBps,
            CancellationCalculationBasis calculationBasis,
            RefundAllocationStrategy allocationStrategy
    ) {}

    @GetMapping
    public ResponseEntity<CancellationPolicyService.PolicyConfigDto> getPolicy(
            @PathVariable UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(policyService.getTenantPolicy(tenantId, principal.getId()));
    }

    @PutMapping
    public ResponseEntity<CancellationPolicyService.PolicyConfigDto> updatePolicy(
            @PathVariable UUID tenantId,
            @Valid @RequestBody UpdateCancellationPolicyRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(policyService.updateTenantPolicy(
                tenantId,
                principal.getId(),
                new CancellationPolicyService.UpdatePolicyCommand(
                        req.policyName(),
                        req.tier1MinHours(),
                        req.tier1RefundBps(),
                        req.tier2MinHours(),
                        req.tier2RefundBps(),
                        req.tier3RefundBps(),
                        req.venueForcedRefundBps(),
                        req.calculationBasis(),
                        req.allocationStrategy()
                )
        ));
    }
}

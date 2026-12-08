package com.grydfynd.venue.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.venue.dto.*;
import com.grydfynd.venue.service.GroundService;
import com.grydfynd.venue.service.PricingRuleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class GroundController {

    private final GroundService groundService;
    private final PricingRuleService pricingRuleService;

    public GroundController(GroundService groundService, PricingRuleService pricingRuleService) {
        this.groundService = groundService;
        this.pricingRuleService = pricingRuleService;
    }

    @PostMapping("/venues/{venueId}/grounds")
    public ResponseEntity<GroundResponse> createGround(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId,
            @Valid @RequestBody CreateGroundRequest request) {
        GroundResponse response = groundService.createGround(principal.getId(), venueId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/venues/{venueId}/grounds")
    public ResponseEntity<List<GroundResponse>> listGroundsByVenue(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId) {
        List<GroundResponse> responses = groundService.listGroundsByVenue(principal.getId(), venueId);
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/grounds/{groundId}")
    public ResponseEntity<GroundResponse> getGround(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID groundId) {
        GroundResponse response = groundService.getGround(principal.getId(), groundId);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/grounds/{groundId}")
    public ResponseEntity<GroundResponse> updateGround(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID groundId,
            @Valid @RequestBody UpdateGroundRequest request) {
        GroundResponse response = groundService.updateGround(principal.getId(), groundId, request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/grounds/{groundId}/status")
    public ResponseEntity<GroundResponse> updateGroundStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID groundId,
            @Valid @RequestBody StatusUpdateRequest request) {
        GroundResponse response = groundService.updateGroundStatus(principal.getId(), groundId, request.getStatus());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/grounds/{groundId}/pricing-rules")
    public ResponseEntity<PricingRuleResponse> createPricingRule(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID groundId,
            @Valid @RequestBody PricingRuleRequest request) {
        PricingRuleResponse response = pricingRuleService.createPricingRule(principal.getId(), groundId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/grounds/{groundId}/pricing-rules")
    public ResponseEntity<List<PricingRuleResponse>> listPricingRules(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID groundId) {
        List<PricingRuleResponse> responses = pricingRuleService.listPricingRules(principal.getId(), groundId);
        return ResponseEntity.ok(responses);
    }

    @DeleteMapping("/pricing-rules/{ruleId}")
    public ResponseEntity<PricingRuleResponse> deactivatePricingRule(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID ruleId) {
        PricingRuleResponse response = pricingRuleService.deactivatePricingRule(principal.getId(), ruleId);
        return ResponseEntity.ok(response);
    }
}

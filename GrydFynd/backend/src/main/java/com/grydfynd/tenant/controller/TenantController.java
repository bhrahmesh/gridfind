package com.grydfynd.tenant.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.tenant.dto.AddStaffRequest;
import com.grydfynd.tenant.dto.TenantCreateRequest;
import com.grydfynd.tenant.dto.TenantMemberResponse;
import com.grydfynd.tenant.dto.TenantResponse;
import com.grydfynd.tenant.dto.UpdateStaffPermissionsRequest;
import com.grydfynd.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    public ResponseEntity<TenantResponse> createTenant(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody TenantCreateRequest request) {
        TenantResponse response = tenantService.createTenant(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenantResponse> getTenant(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        TenantResponse response = tenantService.getTenant(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<TenantMemberResponse>> getTenantMembers(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        List<TenantMemberResponse> members = tenantService.getTenantMembers(principal.getId(), id);
        return ResponseEntity.ok(members);
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<TenantMemberResponse> addStaff(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody AddStaffRequest request) {
        TenantMemberResponse member = tenantService.addStaff(principal.getId(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(member);
    }

    @PutMapping("/{id}/members/{userId}/permissions")
    public ResponseEntity<TenantMemberResponse> updateStaffPermissions(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @PathVariable UUID userId,
            @RequestBody UpdateStaffPermissionsRequest request) {
        return ResponseEntity.ok(
                tenantService.updateStaffPermissions(principal.getId(), id, userId, request));
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<Map<String, String>> revokeStaff(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @PathVariable UUID userId) {
        tenantService.revokeStaff(principal.getId(), id, userId);
        return ResponseEntity.ok(Map.of("message", "Staff membership revoked successfully"));
    }
}

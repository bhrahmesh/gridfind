package com.grydfynd.auth.controller;

import com.grydfynd.auth.dto.UpdateProfileRequest;
import com.grydfynd.auth.dto.UserSummaryResponse;
import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserSummaryResponse> getCurrentUser(
            @AuthenticationPrincipal UserPrincipal principal) {
        UserSummaryResponse response = authService.getCurrentUser(principal.getId());
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/me")
    public ResponseEntity<UserSummaryResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request) {
        UserSummaryResponse response = authService.updateProfile(principal.getId(), request);
        return ResponseEntity.ok(response);
    }
}

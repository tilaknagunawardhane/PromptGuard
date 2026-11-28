package com.promptguard.controller;

import com.promptguard.dto.LoginRequest;
import com.promptguard.dto.LoginResponse;
import com.promptguard.security.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Dashboard login / logout.
 * <pre>
 *   POST /api/v1/auth/login    { "email", "password" } → { "token": "pgs_...", "expiresAt", "user" }   (public)
 *   POST /api/v1/auth/logout   Authorization: Bearer pgs_...  → 204 (the token stops working)
 * </pre>
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.email(), request.password());
    }

    /** {@code @RequestHeader}: read an HTTP header into a parameter. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        authService.logout(authorization.replaceFirst("^Bearer\\s+", ""));
        return ResponseEntity.noContent().build();
    }
}

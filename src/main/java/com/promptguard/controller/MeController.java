package com.promptguard.controller;

import com.promptguard.dto.ChangePasswordRequest;
import com.promptguard.dto.UserResponse;
import com.promptguard.security.AuthService;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Your own account. Any logged-in user (API key or dashboard session).
 * <pre>
 *   GET /api/v1/me             who am I?
 *   PUT /api/v1/me/password    set (first time) or change your dashboard password → 204
 * </pre>
 * Typical first-time flow: a new user calls PUT /me/password with their API key once,
 * then logs in to the dashboard with email + password.
 */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService userService;
    private final AuthService authService;

    public MeController(UserService userService, AuthService authService) {
        this.userService = userService;
        this.authService = authService;
    }

    @GetMapping
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser me) {
        return userService.getUser(me.id());
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal AuthenticatedUser me,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(me.id(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }
}

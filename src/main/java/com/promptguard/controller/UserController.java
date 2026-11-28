package com.promptguard.controller;

import com.promptguard.dto.CreateUserRequest;
import com.promptguard.dto.UserResponse;
import com.promptguard.dto.UserWithApiKeyResponse;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * User management. ADMIN only (enforced in SecurityConfig, not here).
 *
 * <pre>
 *   POST /api/v1/users                    create user → 201 + API key (shown once)
 *   GET  /api/v1/users                    list users
 *   GET  /api/v1/users/{id}               one user
 *   POST /api/v1/users/{id}/api-key       rotate key → new key (shown once)
 *   POST /api/v1/users/{id}/deactivate    soft-delete
 * </pre>
 * Rotate and deactivate are POST "actions" rather than PUT/DELETE, because they aren't
 * plain replace/delete operations on a resource.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserWithApiKeyResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createUser(request));
    }

    @GetMapping
    public List<UserResponse> listUsers() {
        return userService.listUsers();
    }

    @GetMapping("/{id}")
    public UserResponse getUser(@PathVariable Long id) {
        return userService.getUser(id);
    }

    @PostMapping("/{id}/api-key")
    public UserWithApiKeyResponse rotateApiKey(@PathVariable Long id) {
        return userService.rotateApiKey(id);
    }

    /**
     * {@code @AuthenticationPrincipal}: Spring passes in the AuthenticatedUser that our
     * ApiKeyAuthenticationFilter put into the SecurityContext, i.e. the admin making this call.
     */
    @PostMapping("/{id}/deactivate")
    public UserResponse deactivate(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return userService.deactivate(id, me.id());
    }
}

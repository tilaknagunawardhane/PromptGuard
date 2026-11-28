package com.promptguard.controller;

import com.promptguard.dto.UserResponse;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/me}: "who am I?" Any logged-in user.
 * Handy to check that an API key works and which role it has.
 */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService userService;

    public MeController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser me) {
        return userService.getUser(me.id());
    }
}

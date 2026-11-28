package com.promptguard.controller;

import com.promptguard.dto.ProviderStatus;
import com.promptguard.gateway.AiRouter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** {@code GET /api/v1/providers}: routing order + circuit breaker state. ADMIN only. */
@RestController
@RequestMapping("/api/v1/providers")
public class ProviderController {

    private final AiRouter aiRouter;

    public ProviderController(AiRouter aiRouter) {
        this.aiRouter = aiRouter;
    }

    @GetMapping
    public List<ProviderStatus> status() {
        return aiRouter.status();
    }
}

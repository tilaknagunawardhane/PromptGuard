package com.promptguard.gateway;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import com.promptguard.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /v1/chat/completions}: the drop-in OpenAI replacement.
 *
 * <p>The path is deliberately {@code /v1/...} (not {@code /api/v1/...}), exactly like OpenAI's,
 * so a company only changes the BASE URL in its tools:
 * <pre>
 *   before:  https://api.openai.com/v1      + OpenAI key
 *   after:   https://promptguard.acme.com/v1 + PromptGuard key (pg_...)
 * </pre>
 *
 * <p>Extra info goes into response headers so the body stays identical to OpenAI's:
 * <pre>
 *   X-PromptGuard-Decision:   ALLOW | MASK
 *   X-PromptGuard-Detections: 3
 *   X-PromptGuard-Audit-Id:   42
 *   X-PromptGuard-Provider:   openai | mock | cache        (Phase 5)
 *   X-PromptGuard-Cache:      HIT | MISS                   (Phase 5)
 *   X-PromptGuard-Response-Redactions: 0                   (Phase 5)
 * </pre>
 */
@Tag(name = "Gateway", description = "The protected, OpenAI-compatible AI endpoint")
@RestController
@RequestMapping("/v1")
public class GatewayController {

    private final GatewayService gatewayService;

    public GatewayController(GatewayService gatewayService) {
        this.gatewayService = gatewayService;
    }

    /** {@code @Operation}: extra text shown for this endpoint in Swagger UI. */
    @Operation(summary = "OpenAI-compatible chat completion, protected by PromptGuard",
            description = "Masks sensitive data before the AI sees it, restores it in the answer, "
                    + "blocks forbidden data and prompt injection (400), enforces rate limits and budgets (429), "
                    + "and fails over between AI providers (502 only if all fail). "
                    + "Send \"temperature\": 0 to allow cached answers.")
    @PostMapping("/chat/completions")
    public ResponseEntity<ChatCompletionResponse> chat(@Valid @RequestBody ChatCompletionRequest request,
                                                       @AuthenticationPrincipal AuthenticatedUser me) {
        GatewayResult result = gatewayService.chat(request, me);
        return ResponseEntity.ok()
                .header("X-PromptGuard-Decision", result.decision().name())
                .header("X-PromptGuard-Detections", String.valueOf(result.detectionCount()))
                .header("X-PromptGuard-Audit-Id", String.valueOf(result.auditId()))
                .header("X-PromptGuard-Provider", result.provider())
                .header("X-PromptGuard-Cache", result.cacheHit() ? "HIT" : "MISS")
                .header("X-PromptGuard-Response-Redactions", String.valueOf(result.responseRedactions()))
                .body(result.response());
    }
}

package com.promptguard.gateway;

import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import com.promptguard.gateway.dto.ChatMessage;
import com.promptguard.gateway.provider.AiProvider;
import com.promptguard.gateway.provider.AiProviderException;
import com.promptguard.gateway.provider.AiResponse;
import com.promptguard.limits.BudgetService;
import com.promptguard.limits.RateLimiter;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.ProtectionResult;
import com.promptguard.service.ProtectionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * THE GATEWAY PIPELINE: everything PromptGuard promises happens here.
 *
 * <pre>
 *  0. limits          rate limit (per user) → 429;  team budget spent → 429
 *  1. validate        stream=true not supported yet
 *  2. protect         detect + policy + mask every message (one shared token map)
 *  3. blocked?        → audit BLOCKED → throw PromptBlockedException (AI never called)
 *  4. call AI         with the MASKED messages only
 *       failed?       → audit FAILED  → throw AiProviderException
 *  5. restore         put real values back into the AI's answer
 *  6. cost            tokens × price
 *  7. audit           COMPLETED (masked prompt only, never the raw one)
 *  8. respond         OpenAI-format body
 * </pre>
 *
 * <p><b>No {@code @Transactional} here, on purpose:</b>
 * <ol>
 *   <li>An AI call can take 30+ seconds. A transaction would hold a database connection the
 *       whole time; with a pool of ~10 connections, 10 slow requests would freeze the app.</li>
 *   <li>Blocked and failed requests end with an exception. Inside a transaction that would
 *       ROLL BACK their audit rows, deleting exactly the evidence we need. AuditService.record()
 *       has its own short transaction instead.</li>
 * </ol>
 */
@Service
public class GatewayService {

    private static final Logger log = LoggerFactory.getLogger(GatewayService.class);

    private final ProtectionService protectionService;
    private final AiProvider aiProvider;   // whichever ONE implementation is active (mock or openai)
    private final CostCalculator costCalculator;
    private final AuditService auditService;
    private final AiProperties aiProperties;
    private final RateLimiter rateLimiter;
    private final BudgetService budgetService;

    public GatewayService(ProtectionService protectionService, AiProvider aiProvider,
                          CostCalculator costCalculator, AuditService auditService, AiProperties aiProperties,
                          RateLimiter rateLimiter, BudgetService budgetService) {
        this.protectionService = protectionService;
        this.aiProvider = aiProvider;
        this.costCalculator = costCalculator;
        this.auditService = auditService;
        this.aiProperties = aiProperties;
        this.rateLimiter = rateLimiter;
        this.budgetService = budgetService;
    }

    public GatewayResult chat(ChatCompletionRequest request, AuthenticatedUser user) {
        // 0. limits, cheapest first: the rate limiter is pure memory (no DB); the budget needs a query.
        //    Rejected requests are NOT audited: otherwise a flood of requests would flood the audit
        //    table too, which is exactly what rate limiting is meant to prevent.
        rateLimiter.acquire(user.id());
        budgetService.checkCanSpend(user.teamId());

        // 1. validate
        if (Boolean.TRUE.equals(request.stream())) {   // null-safe: stream may be null
            throw new InvalidRequestException("Streaming (stream=true) is not supported yet. Send stream=false.");
        }
        long startNanos = System.nanoTime();   // nanoTime: for measuring durations (not wall-clock time)
        String model = (request.model() == null || request.model().isBlank())
                ? aiProperties.defaultModel()
                : request.model();
        List<ChatMessage> messages = request.messages();

        // 2. protect all message contents together
        ProtectionResult protection = protectionService.protect(
                messages.stream().map(ChatMessage::content).toList());
        List<String> maskedContents = protection.maskedTexts();
        String auditPrompt = renderForAudit(messages, maskedContents);

        // 3. blocked → never reaches the AI
        if (protection.isBlocked()) {
            Long auditId = auditService.record(new AuditEntry(user.id(), user.teamId(), RequestOutcome.BLOCKED, PolicyAction.BLOCK,
                    auditPrompt, protection.detectionCount(), aiProvider.name(), model,
                    null, null, elapsedMs(startNanos), null));
            log.info("Blocked request from user {} (audit {}): {}", user.id(), auditId, protection.blockingTypes());
            throw new PromptBlockedException(protection.blockingTypes(), auditId);
        }

        // 4. call the AI with masked messages. IntStream.range(0, n) = the numbers 0..n-1,
        //    used here to walk two lists (original messages + masked contents) side by side.
        List<ChatMessage> maskedMessages = IntStream.range(0, messages.size())
                .mapToObj(i -> new ChatMessage(messages.get(i).role(), maskedContents.get(i)))
                .toList();

        AiResponse ai;
        try {
            ai = aiProvider.complete(request.with(model, maskedMessages));
        } catch (RuntimeException e) {
            // Our own AiProviderException has a safe message. Anything else is unexpected, so
            // don't store its message (it could contain anything) and wrap it.
            String reason = e instanceof AiProviderException ? e.getMessage() : "Unexpected provider error";
            auditService.record(new AuditEntry(user.id(), user.teamId(), RequestOutcome.FAILED, protection.overall(),
                    auditPrompt, protection.detectionCount(), aiProvider.name(), model,
                    null, null, elapsedMs(startNanos), reason));
            // "pattern matching for instanceof" (Java 16+): checks the type AND casts in one step
            if (e instanceof AiProviderException providerError) {
                throw providerError;
            }
            throw new AiProviderException(reason, e);
        }

        // 5. restore real values in the answer
        String restored = protectionService.restore(ai.content() == null ? "" : ai.content(), protection);

        // 6. cost (null when the model has no configured price)
        BigDecimal cost = costCalculator.cost(ai.model(), ai.promptTokens(), ai.completionTokens()).orElse(null);

        // 7. audit
        Long auditId = auditService.record(new AuditEntry(user.id(), user.teamId(), RequestOutcome.COMPLETED, protection.overall(),
                auditPrompt, protection.detectionCount(), aiProvider.name(), model,
                ai, cost, elapsedMs(startNanos), null));

        // 8. OpenAI-format response
        ChatCompletionResponse response = new ChatCompletionResponse(
                "chatcmpl-pg-" + UUID.randomUUID(),     // unique id, like OpenAI's "chatcmpl-..."
                "chat.completion",
                Instant.now().getEpochSecond(),          // seconds since 1970 (OpenAI's format)
                ai.model(),
                List.of(new ChatCompletionResponse.Choice(0, new ChatMessage("assistant", restored), ai.finishReason())),
                new ChatCompletionResponse.Usage(ai.promptTokens(), ai.completionTokens(),
                        ai.promptTokens() + ai.completionTokens()));

        return new GatewayResult(response, protection.overall(), protection.detectionCount(), auditId);
    }

    /** "[system] ...\n\n[user] ..." using the MASKED contents. */
    static String renderForAudit(List<ChatMessage> messages, List<String> maskedContents) {
        return IntStream.range(0, messages.size())
                .mapToObj(i -> "[" + messages.get(i).role() + "] " + maskedContents.get(i))
                .collect(Collectors.joining("\n\n"));
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;   // nanoseconds → milliseconds
    }
}

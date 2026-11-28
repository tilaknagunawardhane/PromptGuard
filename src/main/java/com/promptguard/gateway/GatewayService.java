package com.promptguard.gateway;

import com.promptguard.cache.ResponseCache;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import com.promptguard.gateway.dto.ChatMessage;
import com.promptguard.gateway.provider.AiProviderException;
import com.promptguard.gateway.provider.AiResponse;
import com.promptguard.limits.BudgetService;
import com.promptguard.limits.RateLimiter;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.ProtectionResult;
import com.promptguard.service.ProtectionService;
import com.promptguard.service.ProtectionService.ResponseScan;
import com.promptguard.service.ProtectionService.TextInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * THE GATEWAY PIPELINE: everything PromptGuard promises happens here.
 *
 * <pre>
 *  0. limits          rate limit (per user) → 429;  team budget spent → 429
 *  1. validate        stream=true not supported yet
 *  2. protect         detect + policy + mask every message; injection checks on USER text only
 *  3. blocked?        → audit BLOCKED → throw PromptBlockedException (AI never called)
 *  4. answer          cache hit (temperature 0)?  else AiRouter: first healthy provider, failover
 *       all failed?   → audit FAILED  → throw AiProviderException
 *  5. scan answer     redact NEW sensitive data the AI produced          (Phase 5)
 *  6. restore         put real values back into the AI's answer
 *  7. cost            tokens × price (0 for cache hits)
 *  8. audit           COMPLETED (masked prompt only, never the raw one)
 *  9. respond         OpenAI-format body + X-PromptGuard-* headers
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

    /** Roles whose messages are written by the company, not the end user. */
    private static final Set<String> TRUSTED_ROLES = Set.of("system", "developer");
    static final String CACHE_PROVIDER = "cache";

    private final ProtectionService protectionService;
    private final AiRouter aiRouter;
    private final ResponseCache responseCache;
    private final CostCalculator costCalculator;
    private final AuditService auditService;
    private final AiProperties aiProperties;
    private final RateLimiter rateLimiter;
    private final BudgetService budgetService;

    public GatewayService(ProtectionService protectionService, AiRouter aiRouter, ResponseCache responseCache,
                          CostCalculator costCalculator, AuditService auditService, AiProperties aiProperties,
                          RateLimiter rateLimiter, BudgetService budgetService) {
        this.protectionService = protectionService;
        this.aiRouter = aiRouter;
        this.responseCache = responseCache;
        this.costCalculator = costCalculator;
        this.auditService = auditService;
        this.aiProperties = aiProperties;
        this.rateLimiter = rateLimiter;
        this.budgetService = budgetService;
    }

    public GatewayResult chat(ChatCompletionRequest request, AuthenticatedUser user) {
        // 0. limits, cheapest first: the rate limiter needs no DB; the budget needs a query.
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
        ProtectionResult protection = protectionService.protectInputs(messages.stream()
                .map(m -> new TextInput(m.content(), TRUSTED_ROLES.contains(m.role())))
                .toList());
        List<String> maskedContents = protection.maskedTexts();
        String auditPrompt = renderForAudit(messages, maskedContents);

        // 3. blocked → never reaches the AI
        if (protection.isBlocked()) {
            Long auditId = auditService.record(AuditEntry.withoutAnswer(user.id(), user.teamId(),
                    RequestOutcome.BLOCKED, PolicyAction.BLOCK, auditPrompt, protection.detectionCount(),
                    null, model, elapsedMs(startNanos), null));
            log.info("Blocked request from user {} (audit {}): {}", user.id(), auditId, protection.blockingTypes());
            throw new PromptBlockedException(protection.blockingTypes(), auditId);
        }

        // 4. get an answer: cache first (if allowed), otherwise the provider chain
        List<ChatMessage> maskedMessages = IntStream.range(0, messages.size())
                .mapToObj(i -> new ChatMessage(messages.get(i).role(), maskedContents.get(i)))
                .toList();
        ChatCompletionRequest maskedRequest = request.with(model, maskedMessages);

        boolean cacheable = ResponseCache.isCacheable(maskedRequest);
        Optional<AiResponse> cached = cacheable ? responseCache.get(maskedRequest) : Optional.empty();

        AiResponse ai;
        String provider;
        if (cached.isPresent()) {
            // A hit costs nothing and used no tokens now, so report 0 tokens (the original
            // call's tokens were already counted when it was first answered).
            AiResponse hit = cached.get();
            ai = new AiResponse(hit.content(), hit.model(), 0, 0, hit.finishReason());
            provider = CACHE_PROVIDER;
        } else {
            try {
                AiRouter.RoutedResponse routed = aiRouter.complete(maskedRequest);
                ai = routed.response();
                provider = routed.provider();
            } catch (RuntimeException e) {
                // Our own AiProviderException has a safe message. Anything else is unexpected, so
                // don't store its message (it could contain anything) and wrap it.
                String reason = e instanceof AiProviderException ? e.getMessage() : "Unexpected provider error";
                auditService.record(AuditEntry.withoutAnswer(user.id(), user.teamId(), RequestOutcome.FAILED,
                        protection.overall(), auditPrompt, protection.detectionCount(), null, model,
                        elapsedMs(startNanos), reason));
                // "pattern matching for instanceof" (Java 16+): checks the type AND casts in one step
                if (e instanceof AiProviderException providerError) {
                    throw providerError;
                }
                throw new AiProviderException(reason, e);
            }
            if (cacheable) {
                responseCache.put(maskedRequest, ai);   // store the MASKED answer: no secrets in Redis
            }
        }

        // 5. scan the answer for NEW sensitive data (before restoring our own tokens)
        ResponseScan scan = protectionService.scanResponse(ai.content() == null ? "" : ai.content());

        // 6. restore real values in the answer
        String restored = protectionService.restore(scan.text(), protection);

        // 7. cost (null when the model has no configured price; zero for a cache hit)
        BigDecimal cost = cached.isPresent()
                ? BigDecimal.ZERO
                : costCalculator.cost(ai.model(), ai.promptTokens(), ai.completionTokens()).orElse(null);

        // 8. audit
        Long auditId = auditService.record(new AuditEntry(user.id(), user.teamId(), RequestOutcome.COMPLETED,
                protection.overall(), auditPrompt, protection.detectionCount(), provider, model,
                ai, cost, elapsedMs(startNanos), null, scan.redactions(), cached.isPresent()));

        // 9. OpenAI-format response
        ChatCompletionResponse response = new ChatCompletionResponse(
                "chatcmpl-pg-" + UUID.randomUUID(),     // unique id, like OpenAI's "chatcmpl-..."
                "chat.completion",
                Instant.now().getEpochSecond(),          // seconds since 1970 (OpenAI's format)
                ai.model(),
                List.of(new ChatCompletionResponse.Choice(0, new ChatMessage("assistant", restored), ai.finishReason())),
                new ChatCompletionResponse.Usage(ai.promptTokens(), ai.completionTokens(),
                        ai.promptTokens() + ai.completionTokens()));

        return new GatewayResult(response, protection.overall(), protection.detectionCount(), auditId,
                provider, cached.isPresent(), scan.redactions());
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

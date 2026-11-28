package com.promptguard.gateway.provider;

/**
 * The upstream AI provider failed (down, timeout, bad key, rate limited...) → HTTP 502 Bad Gateway.
 *
 * <p>502 = "I'm a gateway and the server behind me failed". It tells the client the problem is
 * NOT their request, so retrying later may help.
 *
 * <p>{@code retryable} (Phase 5) tells the router whether trying ANOTHER provider makes sense:
 * <ul>
 *   <li>retryable: provider down, timeout, 5xx, 429 rate limit, 401 bad key → try the next provider</li>
 *   <li>not retryable: 400/404/422, the REQUEST itself is wrong (e.g. unknown model) → every
 *       provider would refuse it, so stop and report the error</li>
 * </ul>
 * The message must never contain prompt content: it is written to the audit log.
 */
public class AiProviderException extends RuntimeException {

    private final boolean retryable;

    public AiProviderException(String message, Throwable cause, boolean retryable) {
        super(message, cause);   // keep the original exception as the "cause" for debugging logs
        this.retryable = retryable;
    }

    public AiProviderException(String message, Throwable cause) {
        this(message, cause, true);
    }

    public AiProviderException(String message) {
        this(message, null, true);
    }

    public boolean isRetryable() {
        return retryable;
    }
}

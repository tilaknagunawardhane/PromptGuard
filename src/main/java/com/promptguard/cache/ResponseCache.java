package com.promptguard.cache;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.provider.AiResponse;

import java.util.Optional;

/**
 * Cache of AI answers, keyed by the MASKED request.
 *
 * <p>Implementations: {@link RedisResponseCache} (REDIS_ENABLED=true) and {@link NoOpResponseCache}
 * (caching off). The "Null Object" pattern: instead of {@code if (cache != null)} checks everywhere,
 * a do-nothing implementation that always misses.
 */
public interface ResponseCache {

    /** @return the cached answer, or empty on a miss (or when the cache is unavailable) */
    Optional<AiResponse> get(ChatCompletionRequest maskedRequest);

    void put(ChatCompletionRequest maskedRequest, AiResponse response);

    /**
     * Only DETERMINISTIC requests are cached: {@code "temperature": 0}. With a higher temperature
     * the user expects a different, creative answer each time, and serving a stored one would
     * silently change that behavior.
     */
    static boolean isCacheable(ChatCompletionRequest request) {
        return request.temperature() != null && request.temperature() == 0.0;
    }
}

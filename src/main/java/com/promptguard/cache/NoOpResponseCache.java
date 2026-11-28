package com.promptguard.cache;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.provider.AiResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Caching switched off (REDIS_ENABLED=false): always a miss, stores nothing. */
@Component
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpResponseCache implements ResponseCache {

    @Override
    public Optional<AiResponse> get(ChatCompletionRequest maskedRequest) {
        return Optional.empty();
    }

    @Override
    public void put(ChatCompletionRequest maskedRequest, AiResponse response) {
        // intentionally empty
    }
}

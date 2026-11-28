package com.promptguard.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptguard.gateway.AiProperties;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.provider.AiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

/**
 * AI answers cached in Redis.
 *
 * <pre>
 *   key   = "pg:cache:v1:" + SHA-256( JSON of the MASKED request )
 *   value = JSON of the AiResponse (still masked: contains tokens, not real values)
 *   TTL   = 60 minutes (Redis deletes it automatically)
 * </pre>
 *
 * <h2>Why caching the MASKED request is clever</h2>
 * <ul>
 *   <li><b>No secrets in Redis:</b> keys and values only contain tokens like {@code <EMAIL_1>}.</li>
 *   <li><b>More hits:</b> "Write a refund email to john@acme.com" and "... to jane@acme.com" BOTH
 *       become "... to &lt;EMAIL_1&gt;", so the same cache entry. Each requester's own token map
 *       restores their own value, so John's answer says john@, Jane's says jane@.</li>
 * </ul>
 * The key is hashed so it has a fixed, short length whatever the prompt size.
 * "v1" in the key lets us change the format later without reading old, incompatible entries.
 *
 * <h2>Graceful degradation</h2>
 * Any Redis error is logged and treated as a MISS (get) or ignored (put). A cache must never be
 * able to break the product: without it, requests are just slower and cost more.
 */
@Component
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "true")
public class RedisResponseCache implements ResponseCache {

    private static final Logger log = LoggerFactory.getLogger(RedisResponseCache.class);
    static final String KEY_PREFIX = "pg:cache:v1:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    public RedisResponseCache(StringRedisTemplate redis, ObjectMapper objectMapper, AiProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.ttl = Duration.ofMinutes(properties.cache().ttlMinutes());
    }

    @Override
    public Optional<AiResponse> get(ChatCompletionRequest maskedRequest) {
        try {
            String json = redis.opsForValue().get(key(maskedRequest));
            return json == null ? Optional.empty() : Optional.of(objectMapper.readValue(json, AiResponse.class));
        } catch (Exception e) {   // Redis down, or unreadable entry → behave like a miss
            log.warn("Response cache read failed, treating as miss: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void put(ChatCompletionRequest maskedRequest, AiResponse response) {
        try {
            redis.opsForValue().set(key(maskedRequest), objectMapper.writeValueAsString(response), ttl);
        } catch (Exception e) {
            log.warn("Response cache write failed, ignoring: {}", e.getClass().getSimpleName());
        }
    }

    /** Same masked request → same JSON → same hash → same key. */
    String key(ChatCompletionRequest maskedRequest) throws JsonProcessingException, NoSuchAlgorithmException {
        byte[] json = objectMapper.writeValueAsString(maskedRequest).getBytes(StandardCharsets.UTF_8);
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(json);
        return KEY_PREFIX + HexFormat.of().formatHex(hash);
    }
}

package com.promptguard.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptguard.gateway.AiProperties;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatMessage;
import com.promptguard.gateway.provider.AiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** No real Redis needed: the template is mocked to test keys and graceful degradation. */
class RedisResponseCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisResponseCache cache = new RedisResponseCache(redis, new ObjectMapper(),
            new AiProperties(List.of("mock"), "m", null, null, null, Map.of()));

    private static ChatCompletionRequest req(String content) {
        return new ChatCompletionRequest("gpt-4o-mini", List.of(new ChatMessage("user", content)), 0.0, null, null);
    }

    @Test
    void sameMaskedRequestGivesSameKeyAndDifferentRequestsDiffer() throws Exception {
        assertThat(cache.key(req("Email <EMAIL_1>"))).isEqualTo(cache.key(req("Email <EMAIL_1>")))
                .startsWith("pg:cache:v1:")
                .hasSize("pg:cache:v1:".length() + 64);   // SHA-256 = 64 hex characters
        assertThat(cache.key(req("Email <EMAIL_1>"))).isNotEqualTo(cache.key(req("Call <PHONE_1>")));
    }

    @Test
    void redisOutageIsTreatedAsAMissNotAnError() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

        assertThat(cache.get(req("x"))).isEmpty();                         // no exception
        cache.put(req("x"), new AiResponse("a", "m", 1, 1, "stop"));      // no exception
    }

    @Test
    void onlyTemperatureZeroIsCacheable() {
        assertThat(ResponseCache.isCacheable(req("x"))).isTrue();
        assertThat(ResponseCache.isCacheable(new ChatCompletionRequest("m", List.of(), null, null, null))).isFalse();
        assertThat(ResponseCache.isCacheable(new ChatCompletionRequest("m", List.of(), 0.7, null, null))).isFalse();
    }
}

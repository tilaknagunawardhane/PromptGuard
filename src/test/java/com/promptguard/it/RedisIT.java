package com.promptguard.it;

import com.promptguard.limits.RateLimitExceededException;
import com.promptguard.limits.RedisRateLimiter;
import com.promptguard.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Things only a REAL Redis can prove: the Lua script and pub/sub.
 * (Unit tests mocked StringRedisTemplate, so the script itself never ran there.)
 */
class RedisIT extends IntegrationTestBase {

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void luaTokenBucketRunsInRedis() {
        RedisRateLimiter limiter = new RedisRateLimiter(redis, 3);   // our own limiter with a small limit
        long userId = 900_000L + (long) (Math.random() * 1000);       // a user id nobody else uses

        limiter.acquire(userId);
        limiter.acquire(userId);
        limiter.acquire(userId);
        assertThatThrownBy(() -> limiter.acquire(userId))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(e -> assertThat(((RateLimitExceededException) e).getRetryAfterSeconds()).isBetween(1L, 20L));

        String key = "pg:rl:" + userId;
        assertThat(redis.hasKey(key)).isTrue();
        assertThat(redis.getExpire(key)).isPositive();   // idle buckets expire by themselves
    }

    /**
     * Adding a keyword → transaction commits → @TransactionalEventListener → refresh + Redis publish.
     * The very next prompt must mask the new keyword.
     */
    @Test
    void newKeywordProtectsTheNextPrompt() throws Exception {
        Employee emp = newEmployee("100");
        String keyword = "Codename" + unique();

        call(HttpMethod.POST, "/api/v1/keywords", ADMIN_KEY, "{\"keyword\":\"" + keyword + "\"}");

        ResponseEntity<String> response = chat(emp.apiKey(),
                "{\"messages\":[{\"role\":\"user\",\"content\":\"Status of " + keyword + "?\"}]}");
        long auditId = Long.parseLong(response.getHeaders().getFirst("X-PromptGuard-Audit-Id"));

        assertThat(auditLogRepository.findById(auditId).orElseThrow().getMaskedPrompt())
                .contains("<CUSTOM_KEYWORD_1>")
                .doesNotContain(keyword);
    }
}

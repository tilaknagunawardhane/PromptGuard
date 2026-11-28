package com.promptguard.sync;

import com.promptguard.detection.detectors.KeywordDetector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Keeps every instance's keyword cache in sync using Redis PUBLISH / SUBSCRIBE.
 *
 * <pre>
 *   instance A: admin adds a keyword → commit → PUBLISH "pg:keywords:changed"
 *                                                     │  Redis delivers to every subscriber
 *   instance A ◄──────────────┬───────────────────────┤
 *   instance B ◄──────────────┘  each one runs KeywordDetector.refresh()
 * </pre>
 * Pub/sub is "fire and forget": an instance that's offline misses the message, but it loads
 * the full list from the database on startup anyway, so it can't stay stale.
 */
@Configuration
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "true")
public class RedisKeywordSync {

    private static final Logger log = LoggerFactory.getLogger(RedisKeywordSync.class);
    static final String CHANNEL = "pg:keywords:changed";

    /** The sending side. */
    @Bean
    public KeywordBroadcaster redisKeywordBroadcaster(StringRedisTemplate redis) {
        return () -> {   // KeywordBroadcaster has one method, so a lambda can implement it
            try {
                redis.convertAndSend(CHANNEL, "changed");
            } catch (RuntimeException e) {
                log.warn("Could not broadcast keyword change (other instances refresh on restart): {}",
                        e.getClass().getSimpleName());
            }
        };
    }

    /** The receiving side: a background listener that refreshes the detector on every message. */
    @Bean
    public RedisMessageListenerContainer keywordListenerContainer(RedisConnectionFactory connectionFactory,
                                                                  KeywordDetector keywordDetector) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener((message, pattern) -> {
            log.info("Keyword change message received, refreshing");
            keywordDetector.refresh();
        }, new ChannelTopic(CHANNEL));
        return container;
    }
}

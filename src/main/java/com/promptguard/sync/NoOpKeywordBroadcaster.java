package com.promptguard.sync;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Without Redis there is only one instance, so there's nobody else to tell. */
@Component
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpKeywordBroadcaster implements KeywordBroadcaster {

    @Override
    public void broadcast() {
        // intentionally empty
    }
}

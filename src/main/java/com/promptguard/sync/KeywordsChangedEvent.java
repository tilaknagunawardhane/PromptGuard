package com.promptguard.sync;

/**
 * "The keyword list changed." Published by KeywordService as a Spring APPLICATION EVENT.
 *
 * <p>Events decouple code: KeywordService doesn't need to know WHO cares about the change
 * (the local detector, other server instances via Redis, maybe an audit log later). It just
 * announces it; listeners react. Adding a new reaction = adding a listener, not editing the service.
 *
 * <p>An empty record: the event itself is the whole message.
 */
public record KeywordsChangedEvent() {
}

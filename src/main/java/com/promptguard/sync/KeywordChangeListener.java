package com.promptguard.sync;

import com.promptguard.detection.detectors.KeywordDetector;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reacts to {@link KeywordsChangedEvent}, but only AFTER the database transaction COMMITS.
 *
 * <p>Why wait for the commit? If we refreshed (or told other instances to refresh) while the
 * transaction was still open, they would read the OLD list, because the change isn't visible to
 * other database connections yet. Or worse: the transaction could roll back, leaving everyone with a
 * keyword that doesn't exist. {@code @TransactionalEventListener(AFTER_COMMIT)} runs only once the
 * change is permanent and visible.
 */
@Component
public class KeywordChangeListener {

    private final KeywordDetector keywordDetector;
    private final KeywordBroadcaster broadcaster;

    public KeywordChangeListener(KeywordDetector keywordDetector, KeywordBroadcaster broadcaster) {
        this.keywordDetector = keywordDetector;
        this.broadcaster = broadcaster;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onKeywordsChanged(KeywordsChangedEvent event) {
        keywordDetector.refresh();   // this instance, immediately
        broadcaster.broadcast();     // all other instances (no-op without Redis)
    }
}

package com.promptguard.sync;

/** Tells OTHER server instances that the keyword list changed. */
public interface KeywordBroadcaster {

    void broadcast();
}

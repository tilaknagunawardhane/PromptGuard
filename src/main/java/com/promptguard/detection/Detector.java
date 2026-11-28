package com.promptguard.detection;

import com.promptguard.entity.DetectorType;

import java.util.List;

/**
 * The CONTRACT every detector follows: "give me text, I give you what I found".
 *
 * <p>This is the <b>Strategy pattern</b>: each kind of data (email, card, API key...)
 * gets its own class with its own way of finding things, but everybody else only
 * talks to this interface. {@link DetectionService} loops over a {@code List<Detector>}
 * and never needs to know which concrete classes exist.
 *
 * <p>Adding a new detector = write one new class with {@code @Component}.
 * Spring finds it and adds it to the list automatically. No other code changes.
 */
public interface Detector {

    /** Which kind of data this detector finds. */
    DetectorType type();

    /**
     * Find every occurrence in the text.
     *
     * @param text the text to scan, never null
     * @return the detections, possibly empty, never null
     */
    List<Detection> detect(String text);
}

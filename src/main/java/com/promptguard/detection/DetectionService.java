package com.promptguard.detection;

import com.promptguard.entity.DetectorType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Runs EVERY detector over a text and returns one clean list of findings.
 *
 * <p><b>How it gets the detectors:</b> the constructor asks for {@code List<Detector>}.
 * Spring finds every bean that implements Detector (all 5 {@code @Component} classes)
 * and passes them in as a list. This class never names a concrete detector.
 *
 * <p><b>The overlap problem:</b> two detectors can claim the same characters. Example:
 * {@code "sk-proj-...123-45-6789..."} could contain something that looks like an SSN
 * inside an API key. Masking both would corrupt the text, so we keep only one per region:
 * <ol>
 *   <li>Longer match wins (it's the more complete explanation of those characters).</li>
 *   <li>Same length → higher {@link #priority} wins (API key beats phone).</li>
 * </ol>
 */
@Service
public class DetectionService {

    private static final Logger log = LoggerFactory.getLogger(DetectionService.class);

    private final List<Detector> detectors;

    public DetectionService(List<Detector> detectors) {
        this.detectors = List.copyOf(detectors);   // immutable copy: nobody can add/remove later
        log.info("Loaded {} detectors: {}", detectors.size(),
                detectors.stream().map(Detector::type).toList());
    }

    /**
     * @param text the text to scan
     * @return non-overlapping detections, sorted by position (left to right)
     */
    public List<Detection> detect(String text) {
        Objects.requireNonNull(text, "text must not be null");

        // 1. Collect everything every detector found.
        List<Detection> all = new ArrayList<>();
        for (Detector detector : detectors) {
            all.addAll(detector.detect(text));    // polymorphism: each detect() behaves differently
        }

        // 2. Best candidates first: longest, then highest priority.
        all.sort(Comparator.comparingInt(Detection::length).reversed()
                .thenComparing(d -> priority(d.type()), Comparator.reverseOrder()));

        // 3. Greedily accept a detection only if it doesn't overlap an already accepted one.
        List<Detection> accepted = new ArrayList<>();
        for (Detection candidate : all) {
            boolean clashes = accepted.stream().anyMatch(candidate::overlaps);
            if (!clashes) {
                accepted.add(candidate);
            }
        }

        // 4. Return in reading order, which the MaskingService needs.
        accepted.sort(Comparator.comparingInt(Detection::start));
        return accepted;
    }

    /**
     * How "dangerous" each type is, used to break ties.
     *
     * <p>A <b>switch expression</b> (Java 14+): each {@code case -> value} returns a value.
     * With no {@code default}, the compiler REQUIRES every enum value to be listed, so if
     * someone adds a new DetectorType and forgets it here, the code won't compile. Mistakes
     * are caught at build time, not in production.
     */
    static int priority(DetectorType type) {
        return switch (type) {
            case PROMPT_INJECTION -> 7;   // added in Phase 5; the build failed until this line existed
            case API_KEY -> 6;
            case CREDIT_CARD -> 5;
            case NATIONAL_ID -> 4;
            case CUSTOM_KEYWORD -> 3;
            case EMAIL -> 2;
            case PHONE -> 1;
        };
    }
}

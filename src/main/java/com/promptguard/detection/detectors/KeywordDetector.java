package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import com.promptguard.detection.Detector;
import com.promptguard.entity.CustomKeyword;
import com.promptguard.entity.DetectorType;
import com.promptguard.repository.CustomKeywordRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds company-specific words ("Project Falcon", "Acme Bank") stored in the database.
 *
 * <p>Unlike the other detectors, its pattern CHANGES at runtime when admins add or remove
 * keywords, so it can't extend RegexDetector (whose pattern is fixed). It implements the
 * {@link Detector} interface directly. Polymorphism still works: DetectionService treats it like
 * any other detector.
 *
 * <p><b>Caching:</b> querying the database on every prompt would be slow. Instead we build ONE
 * compiled Pattern from all keywords and keep it in memory; {@link #refresh()} rebuilds it when
 * the keyword list changes.
 *
 * <p><b>{@code volatile}:</b> request threads READ {@code pattern} while an admin's thread may
 * REPLACE it. Without volatile, the JVM is allowed to let a thread keep seeing an old cached
 * value for a long time. {@code volatile} guarantees every thread sees the newest object as soon
 * as it's assigned. We never modify a Pattern, only swap the whole reference, which is atomic,
 * so no locking is needed.
 */
@Component
public class KeywordDetector implements Detector {

    private static final Logger log = LoggerFactory.getLogger(KeywordDetector.class);

    private final CustomKeywordRepository repository;
    private volatile Pattern pattern;   // null = no keywords configured

    public KeywordDetector(CustomKeywordRepository repository) {
        this.repository = repository;
    }

    @Override
    public DetectorType type() {
        return DetectorType.CUSTOM_KEYWORD;
    }

    /**
     * {@code @PostConstruct}: Spring calls this once, right after creating the bean and injecting its
     * dependencies. Flyway has already run by then, so the table exists.
     */
    @PostConstruct
    public void refresh() {
        List<String> keywords = repository.findAll().stream().map(CustomKeyword::getKeyword).toList();
        this.pattern = buildPattern(keywords);
        log.info("Keyword detector loaded {} keyword(s)", keywords.size());
    }

    @Override
    public List<Detection> detect(String text) {
        Objects.requireNonNull(text, "text must not be null");
        Pattern current = this.pattern;   // read the volatile field ONCE, then use the local copy
        if (current == null) {
            return List.of();
        }
        List<Detection> found = new ArrayList<>();
        Matcher matcher = current.matcher(text);
        while (matcher.find()) {
            found.add(new Detection(DetectorType.CUSTOM_KEYWORD, matcher.start(), matcher.end(), matcher.group()));
        }
        return found;
    }

    /**
     * Builds one case-insensitive pattern: {@code (?<!\w)(?:Project Falcon|Falcon)(?!\w)}.
     * <ul>
     *   <li>{@code Pattern.quote}: treat each keyword as LITERAL text. A keyword like "C++" or
     *       "a.b" contains regex symbols that would otherwise change the meaning (or crash).</li>
     *   <li>Longest first: so "Project Falcon X" wins over "Project Falcon" when both match.</li>
     *   <li>{@code (?<!\w)} / {@code (?!\w)}: whole words only, so "Falcon" doesn't match inside
     *       "Falconry". Lookarounds instead of {@code \b}, because \b misbehaves when a keyword
     *       starts or ends with a symbol like "+".</li>
     *   <li>{@code CASE_INSENSITIVE | UNICODE_CASE}: "falcon", "FALCON", and non-English letters too.</li>
     * </ul>
     * Static and package-visible so it can be unit-tested without a database.
     */
    static Pattern buildPattern(Collection<String> keywords) {
        List<String> cleaned = keywords.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(k -> !k.isEmpty())
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
        if (cleaned.isEmpty()) {
            return null;
        }
        String alternatives = cleaned.stream().map(Pattern::quote).collect(Collectors.joining("|"));
        return Pattern.compile("(?<!\\w)(?:" + alternatives + ")(?!\\w)",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);   // | here = combine two flags (bitwise OR)
    }
}

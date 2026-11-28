package com.promptguard.service;

import com.promptguard.detection.MaskingResult;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.policy.PolicyDecision;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Result of protecting several texts (see {@link ProtectionService}).
 *
 * @param texts        one entry per input text, same order
 * @param tokenToValue ALL tokens across all texts → original values. SECRET: keep in memory
 *                     for this request only, use it to unmask the AI's answer, never store it.
 */
public record ProtectionResult(List<ProtectedText> texts, Map<String, String> tokenToValue) {

    /** One protected text: how it was masked + what the policy decided. */
    public record ProtectedText(MaskingResult masking, PolicyDecision decision) {
        // A record declared INSIDE another type is a "nested record". It's implicitly static,
        // so it doesn't need an outer object. Used as ProtectionResult.ProtectedText.
    }

    public ProtectionResult {
        texts = List.copyOf(texts);
        tokenToValue = Collections.unmodifiableMap(new LinkedHashMap<>(tokenToValue));
    }

    /** Strictest decision across ALL texts: one blocked message blocks the whole request. */
    public PolicyAction overall() {
        return texts.stream()
                .map(t -> t.decision().overall())
                .max(Comparator.naturalOrder())
                .orElse(PolicyAction.ALLOW);
    }

    public boolean isBlocked() {
        return overall() == PolicyAction.BLOCK;
    }

    /** Union of blocking types across all texts, sorted. */
    public Set<DetectorType> blockingTypes() {
        Set<DetectorType> all = new TreeSet<>();
        texts.forEach(t -> all.addAll(t.decision().blockingTypes()));
        return all;
    }

    /** Total number of findings across all texts. */
    public int detectionCount() {
        return texts.stream().mapToInt(t -> t.decision().evaluated().size()).sum();
    }

    /** The masked version of each text, same order as the input. */
    public List<String> maskedTexts() {
        return texts.stream().map(t -> t.masking().maskedText()).toList();
    }

    @Override
    public String toString() {
        return "ProtectionResult[overall=" + overall() + ", detections=" + detectionCount()
                + ", tokens=" + tokenToValue.keySet() + "]";
    }
}

package com.promptguard.policy;

import com.promptguard.detection.Detection;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The policy engine's verdict for one text.
 *
 * @param overall   the strictest action across all detections:
 *                  ALLOW (nothing to do), MASK (send with tokens), BLOCK (don't send at all)
 * @param evaluated every detection with its individual action, in text order
 */
public record PolicyDecision(PolicyAction overall, List<EvaluatedDetection> evaluated) {

    public PolicyDecision {
        evaluated = List.copyOf(evaluated);
    }

    /**
     * Detections whose value must NOT leave as-is: everything that isn't ALLOW.
     * BLOCK values are included too, so even when we show a blocked prompt back to
     * the user (e.g. in /scan) the blocked value is hidden.
     */
    public List<Detection> detectionsToHide() {
        return evaluated.stream()
                .filter(e -> e.action() != PolicyAction.ALLOW)   // enums can be compared with == (one instance each)
                .map(EvaluatedDetection::detection)
                .toList();
    }

    /**
     * Which data types caused the block, e.g. [API_KEY, CREDIT_CARD].
     * TreeSet = a Set (no duplicates) kept in sorted order, so the output is stable.
     */
    public Set<DetectorType> blockingTypes() {
        Set<DetectorType> types = new TreeSet<>();
        for (EvaluatedDetection e : evaluated) {
            if (e.action() == PolicyAction.BLOCK) {
                types.add(e.detection().type());
            }
        }
        return types;
    }

    public boolean isBlocked() {
        return overall == PolicyAction.BLOCK;
    }
}

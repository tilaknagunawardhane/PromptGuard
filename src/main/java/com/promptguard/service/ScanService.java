package com.promptguard.service;

import com.promptguard.detection.Detection;
import com.promptguard.detection.MaskedSpan;
import com.promptguard.dto.DetectionResult;
import com.promptguard.dto.ScanResponse;
import com.promptguard.entity.DetectorType;
import com.promptguard.policy.EvaluatedDetection;
import com.promptguard.policy.PolicyDecision;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@code /scan}: run the protection pipeline on ONE text and describe the result.
 * The pipeline itself (detect → policy → mask) lives in {@link ProtectionService},
 * shared with the gateway.
 */
@Service
public class ScanService {

    private final ProtectionService protectionService;

    public ScanService(ProtectionService protectionService) {
        this.protectionService = protectionService;
    }

    public ScanResponse scan(String text) {
        ProtectionResult result = protectionService.protect(List.of(text));
        ProtectionResult.ProtectedText only = result.texts().get(0);
        PolicyDecision decision = only.decision();

        // Look up which token replaced the value at each start position.
        Map<Integer, String> tokenByStart = new HashMap<>();
        for (MaskedSpan span : only.masking().spans()) {
            tokenByStart.put(span.start(), span.token());
        }

        List<DetectionResult> results = decision.evaluated().stream()
                .map(e -> toResult(e, tokenByStart))
                .toList();

        Map<DetectorType, Long> countsByType = decision.evaluated().stream()
                .map(EvaluatedDetection::detection)
                .collect(Collectors.groupingBy(
                        Detection::type,
                        () -> new EnumMap<>(DetectorType.class),
                        Collectors.counting()));

        // result.tokenToValue() (the secret map) is intentionally NOT put in the response.
        return new ScanResponse(
                decision.overall(),
                decision.blockingTypes(),
                only.masking().maskedText(),
                decision.evaluated().size(),
                countsByType,
                results);
    }

    private static DetectionResult toResult(EvaluatedDetection e, Map<Integer, String> tokenByStart) {
        Detection d = e.detection();
        // get() returns null when not found: exactly what we want for ALLOW (no token)
        return new DetectionResult(d.type(), d.start(), d.end(), e.action(), tokenByStart.get(d.start()));
    }
}

package com.promptguard.service;

import com.promptguard.detection.Detection;
import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskedSpan;
import com.promptguard.detection.MaskingResult;
import com.promptguard.detection.MaskingService;
import com.promptguard.dto.DetectionResult;
import com.promptguard.dto.ScanResponse;
import com.promptguard.entity.DetectorType;
import com.promptguard.policy.EvaluatedDetection;
import com.promptguard.policy.PolicyDecision;
import com.promptguard.policy.PolicyService;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Connects the engine to the API: <b>detect → apply policy → mask → build response</b>.
 *
 * <p>The gateway in Phase 3 will run the same first three steps, then call the AI.
 */
@Service
public class ScanService {

    private final DetectionService detectionService;
    private final PolicyService policyService;
    private final MaskingService maskingService;

    public ScanService(DetectionService detectionService, PolicyService policyService,
                       MaskingService maskingService) {
        this.detectionService = detectionService;
        this.policyService = policyService;
        this.maskingService = maskingService;
    }

    public ScanResponse scan(String text) {
        // 1. find everything
        List<Detection> detections = detectionService.detect(text);

        // 2. ask the policy what to do with each finding
        PolicyDecision decision = policyService.evaluate(detections);

        // 3. hide everything that isn't ALLOW (MASK and BLOCK values)
        MaskingResult masked = maskingService.mask(text, decision.detectionsToHide());

        // 4. build the response
        // Look up which token replaced the value at each start position.
        Map<Integer, String> tokenByStart = new HashMap<>();
        for (MaskedSpan span : masked.spans()) {
            tokenByStart.put(span.start(), span.token());
        }

        List<DetectionResult> results = decision.evaluated().stream()
                .map(e -> toResult(e, tokenByStart))
                .toList();

        Map<DetectorType, Long> countsByType = detections.stream()
                .collect(Collectors.groupingBy(
                        Detection::type,
                        () -> new EnumMap<>(DetectorType.class),
                        Collectors.counting()));

        // masked.tokenToValue() (the secret map) is intentionally NOT put in the response.
        return new ScanResponse(
                decision.overall(),
                decision.blockingTypes(),
                masked.maskedText(),
                detections.size(),
                countsByType,
                results);
    }

    private static DetectionResult toResult(EvaluatedDetection e, Map<Integer, String> tokenByStart) {
        Detection d = e.detection();
        // get() returns null when not found: exactly what we want for ALLOW (no token)
        return new DetectionResult(d.type(), d.start(), d.end(), e.action(), tokenByStart.get(d.start()));
    }
}

package com.promptguard.service;

import com.promptguard.detection.Detection;
import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskingContext;
import com.promptguard.detection.MaskingService;
import com.promptguard.policy.PolicyDecision;
import com.promptguard.policy.PolicyService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * The core protection pipeline used by BOTH /scan and the gateway:
 * <pre>
 *   for each text:  detect → apply policy → mask (sharing one MaskingContext)
 * </pre>
 *
 * <p>Before Phase 3, ScanService did these steps itself. The gateway needs the exact same steps,
 * so they were moved here (a "refactor": same behavior, better structure). Now there is ONE place
 * where the protection rules live, and both features can't drift apart.
 */
@Service
public class ProtectionService {

    private final DetectionService detectionService;
    private final PolicyService policyService;
    private final MaskingService maskingService;

    public ProtectionService(DetectionService detectionService, PolicyService policyService,
                             MaskingService maskingService) {
        this.detectionService = detectionService;
        this.policyService = policyService;
        this.maskingService = maskingService;
    }

    public ProtectionResult protect(List<String> texts) {
        // 1. detect in every text
        List<List<Detection>> detectionsPerText = texts.stream()
                .map(detectionService::detect)
                .toList();

        // 2. one policy decision per text (rules loaded from the DB once)
        List<PolicyDecision> decisions = policyService.evaluateAll(detectionsPerText);

        // 3. mask everything that isn't ALLOW, with shared numbering across texts
        MaskingContext context = maskingService.newContext();
        List<ProtectionResult.ProtectedText> protectedTexts = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            PolicyDecision decision = decisions.get(i);
            var masking = context.mask(texts.get(i), decision.detectionsToHide());
            protectedTexts.add(new ProtectionResult.ProtectedText(masking, decision));
        }

        return new ProtectionResult(protectedTexts, context.tokenToValue());
    }

    /** Restore original values in a text using the result's token map. */
    public String restore(String text, ProtectionResult result) {
        return maskingService.unmask(text, result.tokenToValue());
    }
}

package com.promptguard.service;

import com.promptguard.detection.Detection;
import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskingContext;
import com.promptguard.detection.MaskingService;
import com.promptguard.entity.DetectorType;
import com.promptguard.policy.PolicyDecision;
import com.promptguard.policy.PolicyService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * The core protection pipeline used by BOTH /scan and the gateway:
 * <pre>
 *   for each text:  detect → apply policy → mask (sharing one MaskingContext)
 *   for the AI's answer:  detect → apply policy → REDACT (Phase 5)
 * </pre>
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

    /**
     * One text to protect.
     *
     * @param trusted true for text written by the COMPANY (system / developer messages), false for
     *                text from the user. Trusted text is still masked, but NOT checked for prompt
     *                injection: a system prompt saying "never reveal your system prompt" is a rule,
     *                not an attack. Treating every source the same would block the company's own tools.
     */
    public record TextInput(String text, boolean trusted) {
    }

    /** Protect texts that are all untrusted (e.g. /scan). */
    public ProtectionResult protect(List<String> texts) {
        return protectInputs(texts.stream().map(t -> new TextInput(t, false)).toList());
    }

    public ProtectionResult protectInputs(List<TextInput> inputs) {
        // 1. detect in every text (dropping injection findings in trusted text)
        List<List<Detection>> detectionsPerText = inputs.stream()
                .map(this::detect)
                .toList();

        // 2. one policy decision per text (rules loaded from the DB once)
        List<PolicyDecision> decisions = policyService.evaluateAll(detectionsPerText);

        // 3. mask everything that isn't ALLOW, with shared numbering across texts
        MaskingContext context = maskingService.newContext();
        List<ProtectionResult.ProtectedText> protectedTexts = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            PolicyDecision decision = decisions.get(i);
            var masking = context.mask(inputs.get(i).text(), decision.detectionsToHide());
            protectedTexts.add(new ProtectionResult.ProtectedText(masking, decision));
        }

        return new ProtectionResult(protectedTexts, context.tokenToValue());
    }

    private List<Detection> detect(TextInput input) {
        List<Detection> all = detectionService.detect(input.text());
        if (!input.trusted()) {
            return all;
        }
        return all.stream().filter(d -> d.type() != DetectorType.PROMPT_INJECTION).toList();
    }

    /** Restore original values in a text using the result's token map. */
    public String restore(String text, ProtectionResult result) {
        return maskingService.unmask(text, result.tokenToValue());
    }

    /**
     * Result of scanning the AI's answer.
     *
     * @param text       the answer with new sensitive values replaced by {@code [REDACTED_EMAIL]} etc.
     * @param redactions how many values were removed
     */
    public record ResponseScan(String text, int redactions) {
    }

    /**
     * RESPONSE SCANNING: check the AI's answer BEFORE restoring our tokens.
     *
     * <p>Why before? The AI only ever saw tokens like {@code <EMAIL_1>}. So any REAL email, card
     * number or API key in its answer did NOT come from this user's prompt: the model produced it
     * (memorized training data, another customer's data, a hallucinated secret...). Tokens aren't
     * detected (no @ in {@code <EMAIL_1>}), so only genuinely new data is caught.
     *
     * <p>New data is REDACTED, not tokenized: there's no original value to give back, and the
     * user shouldn't receive it. Same policy rules: ALLOW types stay, MASK/BLOCK types are removed.
     * Injection phrases in answers are ignored: the AI quoting "ignore previous instructions" isn't
     * an attack on us.
     */
    public ResponseScan scanResponse(String maskedAnswer) {
        List<Detection> found = detectionService.detect(maskedAnswer).stream()
                .filter(d -> d.type() != DetectorType.PROMPT_INJECTION)
                .toList();
        if (found.isEmpty()) {
            return new ResponseScan(maskedAnswer, 0);
        }
        List<Detection> toRedact = policyService.evaluate(found).detectionsToHide();
        return new ResponseScan(maskingService.redact(maskedAnswer, toRedact), toRedact.size());
    }
}

package com.promptguard.policy;

import com.promptguard.detection.Detection;
import com.promptguard.dto.PolicyRuleResponse;
import com.promptguard.dto.UpdatePolicyRequest;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.PolicyRule;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.PolicyRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The policy engine: decides what happens to each piece of sensitive data,
 * plus the admin operations to view and change the rules.
 *
 * <p>Rules come from the {@code policy_rules} table, e.g. EMAIL → MASK, CREDIT_CARD → BLOCK.
 */
@Service
public class PolicyService {

    /**
     * Used when a detector type has NO row in the table (e.g. a new detector was added
     * but nobody created its rule yet). "Fail safe": when unsure, protect the data.
     */
    static final PolicyAction DEFAULT_ACTION = PolicyAction.MASK;

    private final PolicyRuleRepository policyRuleRepository;

    public PolicyService(PolicyRuleRepository policyRuleRepository) {
        this.policyRuleRepository = policyRuleRepository;
    }

    /**
     * Apply the rules to a list of detections.
     *
     * <p>The overall decision is the STRICTEST individual action. This works because
     * {@link PolicyAction} declares its values in order ALLOW, MASK, BLOCK, and enums are
     * {@code Comparable} by that declaration order. So {@code max()} = strictest.
     */
    @Transactional(readOnly = true)
    public PolicyDecision evaluate(List<Detection> detections) {
        if (detections.isEmpty()) {
            return new PolicyDecision(PolicyAction.ALLOW, List.of());   // skip the DB query
        }
        return evaluate(detections, loadRules());
    }

    /**
     * Evaluate several texts (e.g. all messages of a chat request) while loading the rules
     * from the database only ONCE, instead of once per message.
     *
     * @param detectionsPerText one list of detections per text, in the same order as the texts
     * @return one decision per text, same order
     */
    @Transactional(readOnly = true)
    public List<PolicyDecision> evaluateAll(List<List<Detection>> detectionsPerText) {
        boolean nothingFound = detectionsPerText.stream().allMatch(List::isEmpty);
        Map<DetectorType, PolicyAction> rules = nothingFound ? Map.of() : loadRules();
        return detectionsPerText.stream()
                .map(detections -> evaluate(detections, rules))
                .toList();
    }

    /** The actual decision logic, shared by both public methods. */
    private PolicyDecision evaluate(List<Detection> detections, Map<DetectorType, PolicyAction> rules) {
        List<EvaluatedDetection> evaluated = new ArrayList<>();
        for (Detection d : detections) {
            PolicyAction action = rules.getOrDefault(d.type(), DEFAULT_ACTION);
            evaluated.add(new EvaluatedDetection(d, action));
        }

        PolicyAction overall = evaluated.stream()
                .map(EvaluatedDetection::action)
                .max(Comparator.naturalOrder())     // returns Optional<PolicyAction>
                .orElse(PolicyAction.ALLOW);        // list can't be empty here, but Optional forces us to decide

        return new PolicyDecision(overall, evaluated);
    }

    /**
     * Reads all rules into a map. A DISABLED rule means the admin switched that check off,
     * so it counts as ALLOW.
     *
     * <p>This hits the database on every request. Fine for now; Phase 5 adds caching.
     */
    private Map<DetectorType, PolicyAction> loadRules() {
        Map<DetectorType, PolicyAction> rules = new EnumMap<>(DetectorType.class);
        for (PolicyRule rule : policyRuleRepository.findAll()) {
            rules.put(rule.getDetectorType(), rule.isEnabled() ? rule.getAction() : PolicyAction.ALLOW);
            //                                 └─ ternary operator: condition ? valueIfTrue : valueIfFalse
        }
        return rules;
    }

    // ---------------- Admin operations ----------------

    @Transactional(readOnly = true)
    public List<PolicyRuleResponse> listRules() {
        return policyRuleRepository.findAll().stream()
                .sorted(Comparator.comparing(PolicyRule::getDetectorType))
                .map(PolicyRuleResponse::from)
                .toList();
    }

    /**
     * Change one rule.
     *
     * <p>Inside a transaction, Hibernate watches loaded entities and writes changed fields to the
     * DB automatically ("dirty checking"), but only when it FLUSHES, normally when the method
     * ends. {@code @PreUpdate} (which sets updatedAt) runs during that flush. If we built the
     * response first, it would show the OLD updatedAt. (Bug found in the live demo.)
     * {@code saveAndFlush} writes now, so the response has the fresh timestamp.
     */
    @Transactional
    public PolicyRuleResponse updateRule(DetectorType type, UpdatePolicyRequest request) {
        PolicyRule rule = policyRuleRepository.findByDetectorType(type)
                .orElseThrow(() -> new ResourceNotFoundException("Policy rule", type));
        rule.setAction(request.action());
        rule.setEnabled(request.enabled());
        PolicyRule saved = policyRuleRepository.saveAndFlush(rule);   // runs UPDATE + @PreUpdate now
        return PolicyRuleResponse.from(saved);
    }
}

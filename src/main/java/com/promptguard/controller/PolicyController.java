package com.promptguard.controller;

import com.promptguard.dto.PolicyRuleResponse;
import com.promptguard.dto.UpdatePolicyRequest;
import com.promptguard.entity.DetectorType;
import com.promptguard.policy.PolicyService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Policy rules. COMPLIANCE_OFFICER and ADMIN only (see SecurityConfig).
 *
 * <pre>
 *   GET /api/v1/policies                   all rules
 *   PUT /api/v1/policies/{detectorType}    change one rule, e.g. PUT /api/v1/policies/EMAIL
 * </pre>
 */
@RestController
@RequestMapping("/api/v1/policies")
public class PolicyController {

    private final PolicyService policyService;

    public PolicyController(PolicyService policyService) {
        this.policyService = policyService;
    }

    @GetMapping
    public List<PolicyRuleResponse> listRules() {
        return policyService.listRules();
    }

    /**
     * Spring converts the URL text "EMAIL" into {@code DetectorType.EMAIL} automatically.
     * An unknown value ("PASSWORD") → MethodArgumentTypeMismatchException → 400.
     * PUT = "replace the rule's settings with these".
     */
    @PutMapping("/{detectorType}")
    public PolicyRuleResponse updateRule(@PathVariable DetectorType detectorType,
                                         @Valid @RequestBody UpdatePolicyRequest request) {
        return policyService.updateRule(detectorType, request);
    }
}

package com.promptguard.policy;

import com.promptguard.detection.Detection;
import com.promptguard.dto.UpdatePolicyRequest;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.PolicyRule;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.PolicyRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PolicyServiceTest {

    private PolicyRuleRepository repository;
    private PolicyService service;

    private static final Detection EMAIL = new Detection(DetectorType.EMAIL, 0, 5, "a@b.c");
    private static final Detection CARD = new Detection(DetectorType.CREDIT_CARD, 10, 26, "4111111111111111");
    private static final Detection PHONE = new Detection(DetectorType.PHONE, 30, 42, "555-123-4567");

    @BeforeEach
    void setUp() {
        repository = mock(PolicyRuleRepository.class);
        service = new PolicyService(repository);
    }

    private static PolicyRule rule(DetectorType type, PolicyAction action, boolean enabled) {
        PolicyRule rule = new PolicyRule(type, action);
        rule.setEnabled(enabled);
        return rule;
    }

    @Test
    void overallDecisionIsTheStrictestAction() {
        when(repository.findAll()).thenReturn(List.of(
                rule(DetectorType.EMAIL, PolicyAction.MASK, true),
                rule(DetectorType.CREDIT_CARD, PolicyAction.BLOCK, true)));

        PolicyDecision decision = service.evaluate(List.of(EMAIL, CARD));

        assertThat(decision.overall()).isEqualTo(PolicyAction.BLOCK);
        assertThat(decision.isBlocked()).isTrue();
        assertThat(decision.blockingTypes()).containsExactly(DetectorType.CREDIT_CARD);
        assertThat(decision.evaluated()).extracting(EvaluatedDetection::action)
                .containsExactly(PolicyAction.MASK, PolicyAction.BLOCK);
    }

    @Test
    void disabledRuleCountsAsAllowAndIsNotHidden() {
        when(repository.findAll()).thenReturn(List.of(
                rule(DetectorType.EMAIL, PolicyAction.BLOCK, false),    // switched off
                rule(DetectorType.PHONE, PolicyAction.MASK, true)));

        PolicyDecision decision = service.evaluate(List.of(EMAIL, PHONE));

        assertThat(decision.overall()).isEqualTo(PolicyAction.MASK);
        assertThat(decision.detectionsToHide()).containsExactly(PHONE);
    }

    @Test
    void missingRuleFallsBackToSafeDefault() {
        when(repository.findAll()).thenReturn(List.of());   // no rules at all

        PolicyDecision decision = service.evaluate(List.of(PHONE));

        assertThat(decision.overall()).isEqualTo(PolicyService.DEFAULT_ACTION).isEqualTo(PolicyAction.MASK);
    }

    @Test
    void noDetectionsMeansAllowWithoutTouchingTheDatabase() {
        PolicyDecision decision = service.evaluate(List.of());

        assertThat(decision.overall()).isEqualTo(PolicyAction.ALLOW);
        verifyNoInteractions(repository);
    }

    @Test
    void evaluateAllLoadsRulesOnlyOnceForManyTexts() {
        when(repository.findAll()).thenReturn(List.of(rule(DetectorType.EMAIL, PolicyAction.MASK, true)));

        List<PolicyDecision> decisions = service.evaluateAll(List.of(List.of(EMAIL), List.of(), List.of(EMAIL)));

        assertThat(decisions).extracting(PolicyDecision::overall)
                .containsExactly(PolicyAction.MASK, PolicyAction.ALLOW, PolicyAction.MASK);
        verify(repository, times(1)).findAll();   // ONE query, not three
    }

    @Test
    void updateRuleChangesActionAndEnabled() {
        PolicyRule existing = rule(DetectorType.EMAIL, PolicyAction.MASK, true);
        when(repository.findByDetectorType(DetectorType.EMAIL)).thenReturn(Optional.of(existing));
        when(repository.saveAndFlush(existing)).thenReturn(existing);

        var response = service.updateRule(DetectorType.EMAIL, new UpdatePolicyRequest(PolicyAction.BLOCK, false));

        assertThat(response.action()).isEqualTo(PolicyAction.BLOCK);
        assertThat(response.enabled()).isFalse();
        assertThat(existing.getAction()).isEqualTo(PolicyAction.BLOCK);   // the entity itself changed
    }

    @Test
    void updateUnknownRuleThrowsNotFound() {
        when(repository.findByDetectorType(DetectorType.EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateRule(DetectorType.EMAIL,
                new UpdatePolicyRequest(PolicyAction.MASK, true)))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}

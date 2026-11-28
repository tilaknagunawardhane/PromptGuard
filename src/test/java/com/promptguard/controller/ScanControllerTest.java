package com.promptguard.controller;

import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskingService;
import com.promptguard.detection.detectors.ApiKeyDetector;
import com.promptguard.detection.detectors.CreditCardDetector;
import com.promptguard.detection.detectors.EmailDetector;
import com.promptguard.detection.detectors.NationalIdDetector;
import com.promptguard.detection.detectors.PhoneDetector;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.PolicyRule;
import com.promptguard.policy.PolicyService;
import com.promptguard.repository.PolicyRuleRepository;
import com.promptguard.service.ProtectionService;
import com.promptguard.service.ScanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WEB test of the scan flow: real detectors + real policy engine + real masking.
 * Only the database is faked (the rules come from a mock repository).
 *
 * <p>{@code addFilters = false} switches security OFF for this test. Access rules are tested
 * separately in SecurityRulesTest; here we only test what the endpoint returns.
 * Keeping the two apart means a failing test points straight at the cause.
 */
@WebMvcTest(ScanController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({ScanService.class, ProtectionService.class, DetectionService.class, PolicyService.class, MaskingService.class,
        EmailDetector.class, PhoneDetector.class, CreditCardDetector.class,
        ApiKeyDetector.class, NationalIdDetector.class})
class ScanControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PolicyRuleRepository policyRuleRepository;

    @BeforeEach
    void rules() {
        PolicyRule phoneOff = new PolicyRule(DetectorType.PHONE, PolicyAction.ALLOW);
        when(policyRuleRepository.findAll()).thenReturn(List.of(
                new PolicyRule(DetectorType.EMAIL, PolicyAction.MASK),
                new PolicyRule(DetectorType.CREDIT_CARD, PolicyAction.BLOCK),
                phoneOff));
    }

    @Test
    void blocksCardMasksEmailAndNeverEchoesSecrets() throws Exception {
        String body = """
                {"text": "My card is 4111 1111 1111 1111, email me at john@acme.com"}
                """;   // text block (Java 15+): multi-line string, no escaping of quotes needed

        mockMvc.perform(post("/api/v1/scan").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("BLOCK"))
                .andExpect(jsonPath("$.blockedBy[0]").value("CREDIT_CARD"))
                .andExpect(jsonPath("$.maskedText").value("My card is <CREDIT_CARD_1>, email me at <EMAIL_1>"))
                .andExpect(jsonPath("$.detectionCount").value(2))
                .andExpect(jsonPath("$.detections[0].action").value("BLOCK"))
                .andExpect(jsonPath("$.detections[1].action").value("MASK"))
                .andExpect(jsonPath("$.detections[1].token").value("<EMAIL_1>"))
                .andExpect(content().string(not(containsString("4111"))))
                .andExpect(content().string(not(containsString("john@acme.com"))));
    }

    @Test
    void allowedDataIsLeftInPlaceWithNoToken() throws Exception {
        mockMvc.perform(post("/api/v1/scan").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"call 555-123-4567\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("ALLOW"))
                .andExpect(jsonPath("$.maskedText").value("call 555-123-4567"))
                .andExpect(jsonPath("$.detections[0].action").value("ALLOW"))
                .andExpect(jsonPath("$.detections[0].token").value(nullValue()));
    }

    @Test
    void rejectsBlankText() throws Exception {
        mockMvc.perform(post("/api/v1/scan").contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.text").value("text is required"));
    }
}

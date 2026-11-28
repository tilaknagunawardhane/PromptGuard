package com.promptguard.controller;

import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskingService;
import com.promptguard.detection.detectors.ApiKeyDetector;
import com.promptguard.detection.detectors.CreditCardDetector;
import com.promptguard.detection.detectors.EmailDetector;
import com.promptguard.detection.detectors.NationalIdDetector;
import com.promptguard.detection.detectors.PhoneDetector;
import com.promptguard.service.ScanService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WEB test: sends fake HTTP requests to the controller and checks the JSON response.
 *
 * <p>{@code @WebMvcTest(ScanController.class)} starts only the web layer (controller, JSON,
 * validation, GlobalExceptionHandler), with no database and no real server. Fast.
 * {@code @Import} adds the real detection classes so we test the full chain end to end.
 * {@code MockMvc} = a fake HTTP client that calls the controller directly.
 */
@WebMvcTest(ScanController.class)
@Import({ScanService.class, DetectionService.class, MaskingService.class,
        EmailDetector.class, PhoneDetector.class, CreditCardDetector.class,
        ApiKeyDetector.class, NationalIdDetector.class})
class ScanControllerTest {

    @Autowired   // field injection is fine in tests: Spring sets this before each test
    private MockMvc mockMvc;

    @Test
    void masksSensitiveDataAndNeverEchoesIt() throws Exception {
        String body = """
                {"text": "My card is 4111 1111 1111 1111, email me at john@acme.com"}
                """;   // text block (Java 15+): multi-line string, no escaping of quotes needed

        mockMvc.perform(post("/api/v1/scan").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedText").value("My card is <CREDIT_CARD_1>, email me at <EMAIL_1>"))
                .andExpect(jsonPath("$.detectionCount").value(2))
                .andExpect(jsonPath("$.countsByType.EMAIL").value(1))
                .andExpect(jsonPath("$.detections[0].type").value("CREDIT_CARD"))
                .andExpect(jsonPath("$.detections[0].start").value(11))
                .andExpect(content().string(not(containsString("4111"))))
                .andExpect(content().string(not(containsString("john@acme.com"))));
    }

    @Test
    void rejectsBlankText() throws Exception {
        mockMvc.perform(post("/api/v1/scan").contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.text").value("text is required"));
    }
}

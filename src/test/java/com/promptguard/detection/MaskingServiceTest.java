package com.promptguard.detection;

import com.promptguard.entity.DetectorType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MaskingServiceTest {

    private final MaskingService masking = new MaskingService();

    /** Helper: build a Detection for the first occurrence of value in text. */
    private static Detection at(String text, String value, DetectorType type) {
        int start = text.indexOf(value);
        return new Detection(type, start, start + value.length(), value);
    }

    @Test
    void replacesValuesWithNumberedTokensPerType() {
        String text = "a@x.com, b@y.com, call 555-123-4567";
        List<Detection> detections = List.of(
                at(text, "a@x.com", DetectorType.EMAIL),
                at(text, "b@y.com", DetectorType.EMAIL),
                at(text, "555-123-4567", DetectorType.PHONE));

        MaskingResult result = masking.mask(text, detections);

        assertThat(result.maskedText()).isEqualTo("<EMAIL_1>, <EMAIL_2>, call <PHONE_1>");
        assertThat(result.tokenToValue()).containsExactly(
                Map.entry("<EMAIL_1>", "a@x.com"),
                Map.entry("<EMAIL_2>", "b@y.com"),
                Map.entry("<PHONE_1>", "555-123-4567"));
    }

    @Test
    void sameValueGetsSameToken() {
        String text = "a@x.com wrote to a@x.com";
        List<Detection> detections = List.of(
                new Detection(DetectorType.EMAIL, 0, 7, "a@x.com"),
                new Detection(DetectorType.EMAIL, 17, 24, "a@x.com"));

        MaskingResult result = masking.mask(text, detections);

        assertThat(result.maskedText()).isEqualTo("<EMAIL_1> wrote to <EMAIL_1>");
        assertThat(result.tokenToValue()).hasSize(1);
        assertThat(result.spans()).hasSize(2);
    }

    @Test
    void noDetectionsLeavesTextUnchanged() {
        MaskingResult result = masking.mask("hello world", List.of());

        assertThat(result.maskedText()).isEqualTo("hello world");
        assertThat(result.isUnchanged()).isTrue();
    }

    /** The full idea: mask → (AI answers using the tokens) → unmask. */
    @Test
    void roundTripRestoresOriginalValuesInAiAnswer() {
        String text = "Draft an email to john@acme.com";
        MaskingResult result = masking.mask(text, List.of(at(text, "john@acme.com", DetectorType.EMAIL)));

        String aiAnswer = "Sure! Here is a draft to <EMAIL_1>: Hi there...";
        assertThat(masking.unmask(aiAnswer, result.tokenToValue()))
                .isEqualTo("Sure! Here is a draft to john@acme.com: Hi there...");
    }

    @Test
    void unmaskLeavesUnknownTokensAndHandlesSpecialCharacters() {
        Map<String, String> tokens = Map.of("<NATIONAL_ID_1>", "pa$$\\word");

        String result = masking.unmask("<NATIONAL_ID_1> and <EMAIL_9>", tokens);

        assertThat(result).isEqualTo("pa$$\\word and <EMAIL_9>");
    }

    @Test
    void tokenOneIsNotReplacedInsideTokenTen() {
        Map<String, String> tokens = Map.of("<EMAIL_1>", "one@x.com", "<EMAIL_10>", "ten@x.com");

        assertThat(masking.unmask("<EMAIL_10> <EMAIL_1>", tokens)).isEqualTo("ten@x.com one@x.com");
    }

    @Test
    void rejectsUnsortedDetections() {
        String text = "a@x.com b@y.com";
        List<Detection> wrongOrder = List.of(
                new Detection(DetectorType.EMAIL, 8, 15, "b@y.com"),
                new Detection(DetectorType.EMAIL, 0, 7, "a@x.com"));

        assertThatThrownBy(() -> masking.mask(text, wrongOrder))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toStringNeverContainsSecretValues() {
        Detection d = new Detection(DetectorType.CREDIT_CARD, 0, 16, "4111111111111111");

        assertThat(d.toString()).doesNotContain("4111");
        assertThat(masking.mask("4111111111111111", List.of(d)).toString()).doesNotContain("4111");
    }
}

package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fake keys are built by joining two strings ("AKIA" + "...").
 * Why? GitHub and other tools scan pushed code for secrets. A complete fake key written
 * literally in a file can trigger those scanners and block your push. Split strings don't.
 */
class ApiKeyDetectorTest {

    private final ApiKeyDetector detector = new ApiKeyDetector();

    private static final String OPENAI = "sk-" + "proj-" + "abcdefghijklmnopqrstuvwxyz012345";
    private static final String AWS = "AKIA" + "IOSFODNN7EXAMPLE";
    private static final String GITHUB = "ghp_" + "a".repeat(36);
    private static final String PRIVATE_KEY = "-----BEGIN RSA " + "PRIVATE KEY-----";

    @Test
    void detectsKnownKeyFormats() {
        for (String key : List.of(OPENAI, AWS, GITHUB, PRIVATE_KEY)) {
            List<Detection> found = detector.detect("my key is " + key + " thanks");

            assertThat(found).as("should detect %s", key.substring(0, 6)).hasSize(1);
            assertThat(found.get(0).value()).isEqualTo(key);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sk-short", "skeleton-key", "AKIA123", "ghp_tooShort", "BEGIN PUBLIC KEY"})
    void ignoresLookalikes(String text) {
        assertThat(detector.detect(text)).isEmpty();
    }
}

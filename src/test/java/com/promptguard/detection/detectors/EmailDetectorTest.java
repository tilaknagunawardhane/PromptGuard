package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import com.promptguard.entity.DetectorType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code @ParameterizedTest} + {@code @ValueSource}: run the SAME test once per value.
 * One method, many cases: easy to add a new case when a bug is found.
 */
class EmailDetectorTest {

    private final EmailDetector detector = new EmailDetector();   // plain object: no Spring needed

    @ParameterizedTest
    @ValueSource(strings = {
            "john@acme.com",
            "john.doe+work@mail.acme.co.uk",
            "a_b-c%d@sub-domain.example.org"
    })
    void detectsValidEmails(String email) {
        List<Detection> found = detector.detect("Contact: " + email + " today");

        assertThat(found).hasSize(1);
        assertThat(found.get(0).value()).isEqualTo(email);
        assertThat(found.get(0).type()).isEqualTo(DetectorType.EMAIL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"john@", "@acme.com", "john at acme dot com", "john@acme", "no email here"})
    void ignoresNonEmails(String text) {
        assertThat(detector.detect(text)).isEmpty();
    }

    @Test
    void reportsCorrectPositions() {
        String text = "mail john@acme.com now";
        Detection d = detector.detect(text).get(0);

        assertThat(d.start()).isEqualTo(5);
        assertThat(d.end()).isEqualTo(18);
        assertThat(text.substring(d.start(), d.end())).isEqualTo("john@acme.com");
    }

    @Test
    void findsMultipleAndIgnoresTrailingPunctuation() {
        List<Detection> found = detector.detect("Send to a@x.com, b@y.org.");

        assertThat(found).extracting(Detection::value).containsExactly("a@x.com", "b@y.org");
    }
}

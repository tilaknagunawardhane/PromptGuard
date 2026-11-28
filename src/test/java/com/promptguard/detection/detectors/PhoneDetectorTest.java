package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneDetectorTest {

    private final PhoneDetector detector = new PhoneDetector();

    @ParameterizedTest
    @ValueSource(strings = {
            "+1 555 123 4567",
            "+94 77 123 4567",
            "+44 (20) 7946 0958",
            "+1-555-123-4567",
            "(555) 123-4567",
            "555-123-4567",
            "555.123.4567",
            "077 123 4567"
    })
    void detectsPhoneNumbers(String phone) {
        List<Detection> found = detector.detect("Call me on " + phone + " please");

        assertThat(found).hasSize(1);
        assertThat(found.get(0).value()).isEqualTo(phone);
    }

    /** Regression test: a bug found during the manual demo. The ")" belongs to the sentence. */
    @Test
    void doesNotSwallowClosingBracketOfSentence() {
        String text = "I am John (+1 555 123 4567).";

        assertThat(detector.detect(text))
                .singleElement()
                .satisfies(d -> assertThat(d.value()).isEqualTo("+1 555 123 4567"));
    }

    /** False positives we must NOT flag: these are not phone numbers. */
    @ParameterizedTest
    @ValueSource(strings = {
            "Order 5551234567 shipped",   // digits with no separators
            "Released on 2026-11-28",     // a date
            "version 1.2.3",
            "Room 12 34",
            "+12"                         // too few digits
    })
    void ignoresNonPhones(String text) {
        assertThat(detector.detect(text)).isEmpty();
    }
}

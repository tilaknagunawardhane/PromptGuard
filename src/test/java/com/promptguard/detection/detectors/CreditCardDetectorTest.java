package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Card numbers below are the PUBLIC test numbers published by card networks
 * (they pass Luhn but can't be charged). Never put real card numbers in code.
 */
class CreditCardDetectorTest {

    private final CreditCardDetector detector = new CreditCardDetector();

    @ParameterizedTest
    @ValueSource(strings = {
            "4111111111111111",      // Visa, no separators
            "4111 1111 1111 1111",   // spaces
            "5500-0000-0000-0004",   // Mastercard, dashes
            "378282246310005",       // Amex, 15 digits
            "4539 1488 0343 6467"
    })
    void detectsLuhnValidCards(String card) {
        List<Detection> found = detector.detect("Card: " + card + ".");

        assertThat(found).hasSize(1);
        assertThat(found.get(0).value()).isEqualTo(card);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "4111 1111 1111 1112",   // last digit changed → fails Luhn
            "1234 5678 9012",        // only 12 digits
            "Invoice 2026112800002"  // long number that fails Luhn
            // NOTE: "2026112800001" WOULD be flagged. About 1 in 10 random numbers pass Luhn by
            // chance. Luhn removes ~90% of false positives, not all. A known, accepted limitation.
    })
    void ignoresNumbersThatAreNotCards(String text) {
        assertThat(detector.detect(text)).isEmpty();
    }

    @Test
    void luhnAlgorithm() {
        assertThat(CreditCardDetector.passesLuhn("4111111111111111")).isTrue();
        assertThat(CreditCardDetector.passesLuhn("79927398713")).isTrue();    // classic textbook example
        assertThat(CreditCardDetector.passesLuhn("79927398710")).isFalse();
    }
}

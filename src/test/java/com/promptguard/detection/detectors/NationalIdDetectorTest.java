package com.promptguard.detection.detectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class NationalIdDetectorTest {

    private final NationalIdDetector detector = new NationalIdDetector();

    @Test
    void detectsSsn() {
        assertThat(detector.detect("SSN: 123-45-6789"))
                .singleElement()
                .satisfies(d -> assertThat(d.value()).isEqualTo("123-45-6789"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "000-12-3456",   // area 000 never issued
            "666-12-3456",   // area 666 never issued
            "900-12-3456",   // 900–999 never issued
            "123-00-4567",   // group 00
            "123-45-0000",   // serial 0000
            "123456789",     // no dashes
            "1123-45-6789"   // part of a longer number
    })
    void ignoresInvalidSsns(String text) {
        assertThat(detector.detect(text)).isEmpty();
    }
}

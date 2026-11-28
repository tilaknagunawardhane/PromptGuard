package com.promptguard.detection;

import com.promptguard.detection.detectors.ApiKeyDetector;
import com.promptguard.detection.detectors.CreditCardDetector;
import com.promptguard.detection.detectors.EmailDetector;
import com.promptguard.detection.detectors.NationalIdDetector;
import com.promptguard.detection.detectors.PhoneDetector;
import com.promptguard.entity.DetectorType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DetectionServiceTest {

    /**
     * A tiny fake detector that always "finds" one fixed range. Lets us test the
     * overlap rules exactly, without depending on real regexes.
     * {@code new Detector() { ... }} is an ANONYMOUS CLASS: a one-off class with no name
     * that implements the interface right here.
     */
    private static Detector fixed(DetectorType type, int start, int end) {
        return new Detector() {
            @Override
            public DetectorType type() {
                return type;
            }

            @Override
            public List<Detection> detect(String text) {
                return List.of(new Detection(type, start, end, text.substring(start, end)));
            }
        };
    }

    @Test
    void longerDetectionWinsWhenTheyOverlap() {
        DetectionService service = new DetectionService(List.of(
                fixed(DetectorType.PHONE, 2, 8),           // shorter
                fixed(DetectorType.EMAIL, 0, 12)));        // longer, covers the phone

        List<Detection> result = service.detect("0123456789abcdef");

        assertThat(result).singleElement()
                .satisfies(d -> assertThat(d.type()).isEqualTo(DetectorType.EMAIL));
    }

    @Test
    void higherPriorityWinsWhenSameLength() {
        DetectionService service = new DetectionService(List.of(
                fixed(DetectorType.PHONE, 0, 10),
                fixed(DetectorType.API_KEY, 0, 10)));

        assertThat(service.detect("0123456789abc")).singleElement()
                .satisfies(d -> assertThat(d.type()).isEqualTo(DetectorType.API_KEY));
    }

    @Test
    void nonOverlappingAreAllKeptAndSortedByPosition() {
        DetectionService service = new DetectionService(List.of(
                fixed(DetectorType.EMAIL, 10, 14),
                fixed(DetectorType.PHONE, 0, 4)));

        assertThat(service.detect("0123456789abcdef"))
                .extracting(Detection::start)
                .containsExactly(0, 10);
    }

    /** All real detectors together on a realistic prompt. */
    @Test
    void realDetectorsOnMixedPrompt() {
        DetectionService service = new DetectionService(List.of(
                new EmailDetector(), new PhoneDetector(), new CreditCardDetector(),
                new ApiKeyDetector(), new NationalIdDetector()));

        String prompt = "Customer john@acme.com (phone +1 555 123 4567, SSN 123-45-6789) "
                + "paid with 4111 1111 1111 1111. Debug with key " + "AKIA" + "IOSFODNN7EXAMPLE";

        assertThat(service.detect(prompt))
                .extracting(Detection::type)
                .containsExactly(DetectorType.EMAIL, DetectorType.PHONE, DetectorType.NATIONAL_ID,
                        DetectorType.CREDIT_CARD, DetectorType.API_KEY);
    }
}

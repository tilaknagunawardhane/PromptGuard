package com.promptguard.detection;

import com.promptguard.entity.DetectorType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MaskingContextTest {

    private static Detection email(String text, String value) {
        int start = text.indexOf(value);
        return new Detection(DetectorType.EMAIL, start, start + value.length(), value);
    }

    @Test
    void numberingAndTokensAreSharedAcrossTexts() {
        MaskingContext context = new MaskingService().newContext();
        String first = "From a@x.com";
        String second = "To b@y.com and a@x.com";

        MaskingResult r1 = context.mask(first, List.of(email(first, "a@x.com")));
        MaskingResult r2 = context.mask(second, List.of(
                email(second, "b@y.com"),
                new Detection(DetectorType.EMAIL, second.lastIndexOf("a@x.com"), second.length(), "a@x.com")));

        assertThat(r1.maskedText()).isEqualTo("From <EMAIL_1>");
        assertThat(r2.maskedText()).isEqualTo("To <EMAIL_2> and <EMAIL_1>");   // continues at 2, reuses 1

        assertThat(r1.tokenToValue()).containsOnlyKeys("<EMAIL_1>");                // per text: only its tokens
        assertThat(context.tokenToValue()).containsOnlyKeys("<EMAIL_1>", "<EMAIL_2>"); // context: all tokens
    }

    @Test
    void separateContextsDoNotShareState() {
        MaskingService service = new MaskingService();
        String text = "a@x.com";

        service.newContext().mask(text, List.of(email(text, "a@x.com")));
        MaskingResult fresh = service.newContext().mask("b@y.com", List.of(email("b@y.com", "b@y.com")));

        assertThat(fresh.maskedText()).isEqualTo("<EMAIL_1>");   // starts from 1 again
    }
}

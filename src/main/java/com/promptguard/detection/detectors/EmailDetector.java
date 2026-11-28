package com.promptguard.detection.detectors;

import com.promptguard.detection.RegexDetector;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Finds email addresses like {@code john.doe+work@acme.co.uk}.
 *
 * <p>Regex, piece by piece:
 * <pre>
 *   \b                    word boundary: don't start in the middle of a word
 *   [A-Za-z0-9._%+-]+     the name part: one or more of these characters
 *   @                     a literal @
 *   [A-Za-z0-9.-]+        the domain:    acme / acme.co
 *   \.[A-Za-z]{2,}        a dot + top-level domain of 2+ letters: .com / .uk
 *   \b                    word boundary at the end
 * </pre>
 * In Java strings a backslash must be doubled: {@code "\\b"} is the regex {@code \b}.
 *
 * <p>{@code @Component} = "Spring, create one of these". Because it implements Detector,
 * Spring includes it in the {@code List<Detector>} given to DetectionService.
 */
@Component
public class EmailDetector extends RegexDetector {

    // static final: compiled ONCE when the class loads, shared by every call.
    private static final Pattern EMAIL =
            Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");

    public EmailDetector() {
        super(DetectorType.EMAIL, EMAIL);   // pass type + pattern to the parent constructor
    }
}

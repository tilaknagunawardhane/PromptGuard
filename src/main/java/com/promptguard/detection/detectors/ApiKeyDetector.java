package com.promptguard.detection.detectors;

import com.promptguard.detection.RegexDetector;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Finds secret keys and credentials that developers often paste into AI chats by accident.
 *
 * <p>Each provider uses a recognizable prefix, which makes these very reliable to detect:
 * <pre>
 *   sk-...  / sk-proj-... / sk-ant-...   OpenAI / Anthropic API keys
 *   AKIA + 16 chars                      AWS access key ID
 *   ghp_ / gho_ / ghu_ / ghs_ / ghr_     GitHub tokens
 *   AIza + 35 chars                      Google API key
 *   xoxb- / xoxp- ...                    Slack tokens
 *   -----BEGIN ... PRIVATE KEY-----      private key files (SSH, TLS)
 * </pre>
 * Multiple patterns are joined with {@code |} (regex OR) into one Pattern,
 * so the text is scanned only once.
 */
@Component
public class ApiKeyDetector extends RegexDetector {

    private static final Pattern API_KEY = Pattern.compile(String.join("|",
            "\\bsk-(?:ant-|proj-)?[A-Za-z0-9_-]{20,}",
            "\\bAKIA[0-9A-Z]{16}\\b",
            "\\bgh[pousr]_[A-Za-z0-9]{36,}\\b",
            "\\bAIza[0-9A-Za-z_-]{35}",
            "\\bxox[abprs]-[A-Za-z0-9-]{10,}",
            "-----BEGIN [A-Z ]*PRIVATE KEY-----"));

    public ApiKeyDetector() {
        super(DetectorType.API_KEY, API_KEY);
    }
}

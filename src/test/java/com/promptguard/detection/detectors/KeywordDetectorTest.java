package com.promptguard.detection.detectors;

import com.promptguard.detection.Detection;
import com.promptguard.entity.CustomKeyword;
import com.promptguard.repository.CustomKeywordRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KeywordDetectorTest {

    private static List<String> found(Pattern pattern, String text) {
        return pattern.matcher(text).results().map(r -> r.group()).toList();
    }

    @Test
    void matchesWholeWordsCaseInsensitively() {
        Pattern p = KeywordDetector.buildPattern(List.of("Falcon"));

        assertThat(found(p, "Status of FALCON and falcon?")).containsExactly("FALCON", "falcon");
        assertThat(found(p, "Falconry is a hobby")).isEmpty();   // not inside other words
    }

    @Test
    void longestKeywordWins() {
        Pattern p = KeywordDetector.buildPattern(List.of("Project Falcon", "Project Falcon X"));

        assertThat(found(p, "Launch Project Falcon X today")).containsExactly("Project Falcon X");
    }

    @Test
    void regexSymbolsInKeywordsAreTreatedLiterally() {
        Pattern p = KeywordDetector.buildPattern(List.of("C++ engine", "a.b"));

        assertThat(found(p, "Our C++ engine")).containsExactly("C++ engine");
        assertThat(found(p, "axb")).isEmpty();   // "." must NOT mean "any character"
    }

    @Test
    void noKeywordsMeansNoPattern() {
        assertThat(KeywordDetector.buildPattern(List.of())).isNull();
        assertThat(KeywordDetector.buildPattern(List.of("  "))).isNull();
    }

    @Test
    void refreshLoadsFromRepositoryAndDetects() {
        CustomKeywordRepository repo = mock(CustomKeywordRepository.class);
        when(repo.findAll()).thenReturn(List.of(new CustomKeyword("Acme Bank")));
        KeywordDetector detector = new KeywordDetector(repo);

        assertThat(detector.detect("Acme Bank wants a loan")).isEmpty();   // not loaded yet

        detector.refresh();
        List<Detection> detections = detector.detect("Email the acme bank team");
        assertThat(detections).singleElement().satisfies(d -> {
            assertThat(d.value()).isEqualTo("acme bank");
            assertThat(d.start()).isEqualTo(10);
        });
    }
}

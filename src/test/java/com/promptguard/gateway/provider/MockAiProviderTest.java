package com.promptguard.gateway.provider;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MockAiProviderTest {

    private final MockAiProvider provider = new MockAiProvider();

    @Test
    void echoesTheLastUserMessageIncludingTokens() {
        AiResponse response = provider.complete(new ChatCompletionRequest(null, List.of(
                new ChatMessage("system", "be nice"),
                new ChatMessage("user", "first"),
                new ChatMessage("assistant", "ok"),
                new ChatMessage("user", "Email <EMAIL_1>")), null, null, null));

        assertThat(response.content()).isEqualTo("[mock] You said: Email <EMAIL_1>");
        assertThat(response.model()).isEqualTo("mock-echo");
        assertThat(response.promptTokens()).isPositive();
    }

    @Test
    void leakCommandSimulatesAModelLeakingData() {
        AiResponse response = provider.complete(new ChatCompletionRequest(null,
                List.of(new ChatMessage("user", "/mock-leak please")), null, null, null));

        assertThat(response.content()).contains("leaked.person@example.com").contains("sk-proj-");
    }

    @Test
    void tokenEstimateRoundsUp() {
        assertThat(MockAiProvider.estimateTokens(0)).isZero();
        assertThat(MockAiProvider.estimateTokens(1)).isEqualTo(1);
        assertThat(MockAiProvider.estimateTokens(4)).isEqualTo(1);
        assertThat(MockAiProvider.estimateTokens(5)).isEqualTo(2);
    }
}

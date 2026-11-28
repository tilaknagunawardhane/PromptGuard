package com.promptguard.gateway.provider;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * A fake AI for development, tests and demos: free, instant, works offline.
 *
 * <p>It echoes the last user message back. That makes the masking visible:
 * the mock receives {@code "Email <EMAIL_1>"}, answers {@code "...Email <EMAIL_1>"}, and the
 * gateway restores it to {@code "...Email john@acme.com"} before the user sees it.
 *
 * <p>{@code @ConditionalOnProperty}: Spring only creates this bean when
 * {@code promptguard.ai.provider=mock}. {@code matchIfMissing = true} makes it the default,
 * so the app works out of the box with no API key.
 */
@Component
@ConditionalOnProperty(name = "promptguard.ai.provider", havingValue = "mock", matchIfMissing = true)
public class MockAiProvider implements AiProvider {

    static final String MODEL = "mock-echo";

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public AiResponse complete(ChatCompletionRequest request) {
        List<ChatMessage> messages = request.messages();

        // Find the LAST user message by walking the list backwards.
        String lastUser = "";
        for (int i = messages.size() - 1; i >= 0; i--) {
            if ("user".equals(messages.get(i).role())) {   // "literal".equals(x) is null-safe
                lastUser = messages.get(i).content();
                break;                                      // stop the loop early
            }
        }

        String reply = "[mock] You said: " + lastUser;

        int promptChars = messages.stream().mapToInt(m -> m.content().length()).sum();
        return new AiResponse(reply, MODEL, estimateTokens(promptChars), estimateTokens(reply.length()), "stop");
    }

    /** Rough rule of thumb for English text: about 4 characters per token. Rounded up. */
    static int estimateTokens(int characters) {
        return (characters + 3) / 4;   // integer division drops decimals; +3 makes it round UP
    }
}

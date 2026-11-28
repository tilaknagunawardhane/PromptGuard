package com.promptguard.gateway.provider;

import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatMessage;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * A fake AI for development, tests and demos: free, instant, works offline.
 *
 * <p>It echoes the last user message back. That makes the masking visible:
 * the mock receives {@code "Email <EMAIL_1>"}, answers {@code "...Email <EMAIL_1>"}, and the
 * gateway restores it to {@code "...Email john@acme.com"} before the user sees it.
 *
 * <p><b>Demo command:</b> a message starting with {@code /mock-leak} makes the mock answer with
 * sensitive data of its OWN, simulating a model that leaks memorized data. Used to demonstrate
 * response scanning. (Fake values, built from pieces so secret scanners don't flag this file.)
 *
 * <p>Since Phase 5 it is always available; AI_ROUTING decides whether it's used.
 */
@Component
public class MockAiProvider implements AiProvider {

    static final String MODEL = "mock-echo";
    static final String LEAK_COMMAND = "/mock-leak";
    static final String LEAK_ANSWER = "Sure! Contact leaked.person@example.com and use key sk-"
            + "proj-" + "FAKEKEYFORDEMO0123456789abcdef" + " to log in.";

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

        String reply = lastUser.startsWith(LEAK_COMMAND) ? LEAK_ANSWER : "[mock] You said: " + lastUser;

        int promptChars = messages.stream().mapToInt(m -> m.content().length()).sum();
        return new AiResponse(reply, MODEL, estimateTokens(promptChars), estimateTokens(reply.length()), "stop");
    }

    /** Rough rule of thumb for English text: about 4 characters per token. Rounded up. */
    static int estimateTokens(int characters) {
        return (characters + 3) / 4;   // integer division drops decimals; +3 makes it round UP
    }
}

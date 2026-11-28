package com.promptguard.gateway;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.Role;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import com.promptguard.gateway.dto.ChatMessage;
import com.promptguard.gateway.provider.AiProviderException;
import com.promptguard.limits.BudgetExceededException;
import com.promptguard.limits.RateLimitExceededException;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.security.ApiKeyService;
import com.promptguard.security.SecurityConfig;
import com.promptguard.security.SecurityErrorHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web test for /v1/chat/completions: HTTP status codes, headers, and OpenAI-format errors.
 * Security is ON (real SecurityConfig + filter); the GatewayService is a mock.
 */
@WebMvcTest(GatewayController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, ApiKeyService.class})
class GatewayControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ApiKeyService apiKeyService;

    @MockitoBean
    private AppUserRepository userRepository;
    @MockitoBean
    private com.promptguard.security.SessionService sessionService;   // the auth filter needs it since the dashboard login was added
    @MockitoBean
    private GatewayService gatewayService;

    private String key;

    private static final String VALID_BODY = """
            {"model": "gpt-4o-mini", "messages": [{"role": "user", "content": "hello"}]}
            """;

    @BeforeEach
    void setUp() {
        key = apiKeyService.generateKey();
        when(userRepository.findByApiKeyHash(anyString())).thenReturn(Optional.empty());
        when(userRepository.findByApiKeyHash(apiKeyService.hash(key)))
                .thenReturn(Optional.of(new AppUser("e@acme.com", "Emp", Role.EMPLOYEE, null)));
    }

    private MockHttpServletRequestBuilder chat(String body) {
        return post("/v1/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    @Test
    void successReturnsOpenAiBodyAndPromptGuardHeaders() throws Exception {
        ChatCompletionResponse body = new ChatCompletionResponse("chatcmpl-pg-1", "chat.completion", 1L, "gpt-4o-mini",
                List.of(new ChatCompletionResponse.Choice(0, new ChatMessage("assistant", "Hi!"), "stop")),
                new ChatCompletionResponse.Usage(3, 2, 5));
        when(gatewayService.chat(any(), any())).thenReturn(new GatewayResult(body, PolicyAction.MASK, 1, 7L, "openai", false, 0));

        mockMvc.perform(chat(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("X-PromptGuard-Decision", "MASK"))
                .andExpect(header().string("X-PromptGuard-Audit-Id", "7"))
                .andExpect(jsonPath("$.object").value("chat.completion"))
                .andExpect(jsonPath("$.choices[0].message.content").value("Hi!"))
                .andExpect(jsonPath("$.choices[0].finish_reason").value("stop"))   // snake_case like OpenAI
                .andExpect(jsonPath("$.usage.total_tokens").value(5));
    }

    @Test
    void blockedReturnsOpenAiStyleError() throws Exception {
        when(gatewayService.chat(any(), any()))
                .thenThrow(new PromptBlockedException(Set.of(DetectorType.CREDIT_CARD), 12L));

        mockMvc.perform(chat(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-PromptGuard-Decision", "BLOCK"))
                .andExpect(header().string("X-PromptGuard-Audit-Id", "12"))
                .andExpect(jsonPath("$.error.type").value("policy_violation"))
                .andExpect(jsonPath("$.error.code").value("prompt_blocked"))
                .andExpect(jsonPath("$.error.blocked_types[0]").value("CREDIT_CARD"));
    }

    @Test
    void rateLimitReturns429WithRetryAfter() throws Exception {
        when(gatewayService.chat(any(), any())).thenThrow(new RateLimitExceededException(60, 3));

        mockMvc.perform(chat(VALID_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3"))
                .andExpect(jsonPath("$.error.type").value("rate_limit_exceeded"));
    }

    @Test
    void budgetExceededReturns429InsufficientQuota() throws Exception {
        when(gatewayService.chat(any(), any()))
                .thenThrow(new BudgetExceededException("Support", java.math.BigDecimal.TEN, java.math.BigDecimal.TEN));

        mockMvc.perform(chat(VALID_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().doesNotExist(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.error.type").value("insufficient_quota"))
                .andExpect(jsonPath("$.error.code").value("team_budget_exceeded"));
    }

    @Test
    void providerFailureReturns502() throws Exception {
        when(gatewayService.chat(any(), any())).thenThrow(new AiProviderException("AI provider unreachable"));

        mockMvc.perform(chat(VALID_BODY))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.type").value("upstream_error"))
                .andExpect(jsonPath("$.error.message").value("AI provider unreachable"));
    }

    /** Proves @Order works: the gateway handler wins over GlobalExceptionHandler for validation. */
    @Test
    void validationErrorsUseOpenAiFormatToo() throws Exception {
        mockMvc.perform(chat("{\"messages\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.message").value("messages: messages must not be empty"));
    }

    @Test
    void invalidRoleIsRejected() throws Exception {
        mockMvc.perform(chat("{\"messages\": [{\"role\": \"hacker\", \"content\": \"hi\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"));
    }

    @Test
    void noKeyIs401() throws Exception {
        mockMvc.perform(post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
    }
}

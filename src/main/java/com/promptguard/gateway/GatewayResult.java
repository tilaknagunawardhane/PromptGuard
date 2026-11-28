package com.promptguard.gateway;

import com.promptguard.entity.PolicyAction;
import com.promptguard.gateway.dto.ChatCompletionResponse;

/**
 * What GatewayService hands back to the controller: the OpenAI-format body, plus extra
 * PromptGuard information the controller puts into response HEADERS (so the body stays
 * 100% OpenAI-compatible).
 */
public record GatewayResult(ChatCompletionResponse response, PolicyAction decision, int detectionCount, Long auditId) {
}

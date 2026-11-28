package com.promptguard.gateway;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.promptguard.entity.DetectorType;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.gateway.provider.AiProviderException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Set;
import java.util.TreeSet;

/**
 * Errors from the GATEWAY use OpenAI's error format, so OpenAI client libraries show our message:
 * <pre>
 * { "error": { "message": "...", "type": "policy_violation", "code": "prompt_blocked", "blocked_types": ["CREDIT_CARD"] } }
 * </pre>
 *
 * <p>{@code assignableTypes = GatewayController.class}: this advice applies ONLY to that controller.
 * {@code @Order(HIGHEST_PRECEDENCE)}: when both this and GlobalExceptionHandler can handle an
 * exception (e.g. validation errors), this one is asked first. Other controllers keep the
 * normal PromptGuard error format.
 */
@RestControllerAdvice(assignableTypes = GatewayController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayExceptionHandler {

    /** OpenAI's error envelope: {@code { "error": { ... } }}. */
    public record OpenAiError(Detail error) {

        @JsonInclude(JsonInclude.Include.NON_EMPTY)   // omit blocked_types when empty/null
        public record Detail(String message, String type, String code,
                             @JsonProperty("blocked_types") Set<DetectorType> blockedTypes) {
        }
    }

    /**
     * Blocked by policy → 400. Same status OpenAI uses for its own content-policy refusals:
     * the problem is in the request, and sending it again unchanged won't help.
     */
    @ExceptionHandler(PromptBlockedException.class)
    public ResponseEntity<OpenAiError> handleBlocked(PromptBlockedException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .header("X-PromptGuard-Decision", "BLOCK")
                .header("X-PromptGuard-Audit-Id", String.valueOf(ex.getAuditId()))
                .body(error(ex.getMessage(), "policy_violation", "prompt_blocked", new TreeSet<>(ex.getBlockedTypes())));
    }

    /** The AI behind us failed → 502 Bad Gateway. */
    @ExceptionHandler(AiProviderException.class)
    public ResponseEntity<OpenAiError> handleProvider(AiProviderException ex) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(error(ex.getMessage(), "upstream_error", "provider_unavailable", null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<OpenAiError> handleValidation(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldError();
        String message = first == null ? "Invalid request" : first.getField() + ": " + first.getDefaultMessage();
        return badRequest(message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<OpenAiError> handleUnreadable(HttpMessageNotReadableException ex) {
        return badRequest("Request body is missing or is not valid JSON (message content must be a string)");
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<OpenAiError> handleInvalid(InvalidRequestException ex) {
        return badRequest(ex.getMessage());
    }

    private static ResponseEntity<OpenAiError> badRequest(String message) {
        return ResponseEntity.badRequest().body(error(message, "invalid_request_error", "invalid_request", null));
    }

    private static OpenAiError error(String message, String type, String code, Set<DetectorType> blocked) {
        return new OpenAiError(new OpenAiError.Detail(message, type, code, blocked));
    }
}

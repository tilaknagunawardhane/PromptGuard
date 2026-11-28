package com.promptguard.dto;

import com.promptguard.entity.PolicyAction;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code PUT /api/v1/policies/{detectorType}}:
 * <pre>{ "action": "BLOCK", "enabled": true }</pre>
 * Jackson converts the text "BLOCK" into {@code PolicyAction.BLOCK}. An unknown value like
 * "DELETE" makes the JSON unreadable → 400 from GlobalExceptionHandler.
 *
 * <p>{@code Boolean} (boxed), not {@code boolean}: a primitive would silently become
 * {@code false} if the client forgot the field. Boxed stays null, so @NotNull catches it.
 */
public record UpdatePolicyRequest(
        @NotNull(message = "action is required") PolicyAction action,
        @NotNull(message = "enabled is required") Boolean enabled
) {
}

package com.promptguard.dto;

import java.time.Instant;
import java.util.Map;

/**
 * The SAME error shape for every error in the API, so clients only have to handle one format:
 * <pre>
 * {
 *   "timestamp": "2026-11-28T10:00:00Z",
 *   "status": 400,
 *   "error": "Bad Request",
 *   "message": "Validation failed",
 *   "path": "/api/v1/teams",
 *   "fieldErrors": { "name": "name is required" }
 * }
 * </pre>
 *
 * @param fieldErrors which input field failed and why (empty map when not a validation error)
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
}

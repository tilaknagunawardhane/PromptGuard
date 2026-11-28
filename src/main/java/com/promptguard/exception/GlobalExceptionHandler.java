package com.promptguard.exception;

import com.promptguard.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.promptguard.security.InvalidCredentialsException;
import com.promptguard.security.TooManyLoginAttemptsException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Catches exceptions thrown from ANY controller and turns them into clean JSON errors.
 *
 * <p>{@code @RestControllerAdvice} = "apply these handlers to every @RestController".
 * Each {@code @ExceptionHandler(X.class)} method runs when an exception of type X
 * (or a subclass of X) escapes a controller. Spring picks the MOST SPECIFIC match,
 * so {@code handleUnexpected(Exception)} only runs when nothing more specific fits.
 *
 * <p>Without this class, Spring would return its own default error format and
 * sometimes internal details. With it: one consistent, safe format.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    // A logger writes messages to the console/log file. One per class, shared (static).
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** ID not found → 404. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex,
                                                        HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request, Map.of());
    }

    /** Unique value already taken → 409. */
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ErrorResponse> handleDuplicate(DuplicateResourceException ex,
                                                         HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request, Map.of());
    }

    /**
     * The DATABASE rejected a duplicate (UNIQUE constraint) → 409.
     * Our service checks for duplicates first, but if two requests arrive at the same
     * moment both checks can pass; the database constraint is the final guard.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return build(HttpStatus.CONFLICT, "The request conflicts with existing data", request, Map.of());
    }

    /** {@code @Valid} failed (e.g. blank name) → 400, with a message per field. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex,
                                                          HttpServletRequest request) {
        // LinkedHashMap keeps insertion order, so errors appear in a stable order.
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            // putIfAbsent: if one field breaks two rules, keep the first message only.
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return build(HttpStatus.BAD_REQUEST, "Validation failed", request, fieldErrors);
    }

    /** Wrong email or password → 401 (one message for every reason, see InvalidCredentialsException). */
    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadLogin(InvalidCredentialsException ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request, Map.of());
    }

    /** Brute-force protection → 429 + Retry-After. */
    @ExceptionHandler(TooManyLoginAttemptsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyLogins(TooManyLoginAttemptsException ex,
                                                             HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), request, Map.of());
        return ResponseEntity.status(response.getStatusCode())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(response.getBody());
    }

    /** Business rule broken (e.g. employee without a team) → 400. */
    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(InvalidRequestException ex,
                                                              HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request, Map.of());
    }

    /**
     * A URL part has the wrong type, e.g. {@code /api/v1/teams/abc} (needs a number) or
     * {@code /api/v1/policies/PASSWORD} (not a DetectorType) → 400 instead of a 500.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        String message = "Invalid value '" + ex.getValue() + "' for '" + ex.getName() + "'";
        return build(HttpStatus.BAD_REQUEST, message, request, Map.of());
    }

    /** Broken JSON or wrong type (e.g. "abc" for a number) → 400. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex,
                                                          HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Request body is missing or is not valid JSON", request, Map.of());
    }

    /**
     * Safety net for anything unexpected (a bug) → 500.
     * We LOG the full details for ourselves, but send the client only a generic message,
     * because stack traces can reveal internal information to attackers.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", request, Map.of());
    }

    /** Shared helper so every handler builds the response the same way (DRY). */
    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message,
                                                HttpServletRequest request,
                                                Map<String, String> fieldErrors) {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),              // 404
                status.getReasonPhrase(),    // "Not Found"
                message,
                request.getRequestURI(),     // "/api/v1/teams/99"
                fieldErrors);
        return ResponseEntity.status(status).body(body);
    }
}

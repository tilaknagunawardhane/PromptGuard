package com.promptguard.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptguard.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Writes 401 and 403 errors in the SAME JSON format as GlobalExceptionHandler.
 *
 * <p>Why a separate class? Security rejects a request in the FILTER chain, before any
 * controller runs, so {@code @RestControllerAdvice} never sees these errors. Spring
 * Security has its own two hooks instead:
 * <ul>
 *   <li>{@link AuthenticationEntryPoint}: "you're not logged in" → <b>401 Unauthorized</b></li>
 *   <li>{@link AccessDeniedHandler}: "logged in, but not allowed" → <b>403 Forbidden</b></li>
 * </ul>
 * One class implements both interfaces (a class can implement many interfaces).
 */
@Component
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;   // Spring Boot's configured JSON converter

    public SecurityErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Not authenticated: no key, wrong key, or deactivated user. */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException ex) throws IOException {
        // The same message for every case on purpose: telling an attacker "this key exists
        // but is deactivated" would leak information.
        write(response, request, HttpStatus.UNAUTHORIZED,
                "Missing or invalid API key. Send header: Authorization: Bearer <your key>");
    }

    /** Authenticated, but the role isn't allowed here. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException ex) throws IOException {
        write(response, request, HttpStatus.FORBIDDEN, "You do not have permission to access this resource");
    }

    private void write(HttpServletResponse response, HttpServletRequest request,
                       HttpStatus status, String message) throws IOException {
        ErrorResponse body = new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(),
                message, request.getRequestURI(), Map.of());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);   // Java object → JSON bytes
    }
}

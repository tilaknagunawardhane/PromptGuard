package com.promptguard.security;

import com.promptguard.repository.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs BEFORE every controller and answers: "which user is this request from?"
 *
 * <pre>
 *   Authorization: Bearer pg_Xb3k...      ← header the client sends (same style as OpenAI)
 *        │
 *        ▼  hash it (SHA-256) → look up app_users.api_key_hash
 *   found + active?  → put AuthenticatedUser into the SecurityContext → request continues
 *   otherwise        → leave the context empty → Spring Security answers 401 later
 * </pre>
 *
 * <p>The filter itself never rejects a request. It only identifies the user. The access
 * RULES live in SecurityConfig. One class, one job.
 *
 * <p><b>Not a {@code @Component} on purpose.</b> Spring Boot automatically registers every Filter
 * bean with the web server, so a {@code @Component} filter would run TWICE (once by the server,
 * once inside Spring Security). SecurityConfig creates it with {@code new} instead.
 *
 * <p>{@code OncePerRequestFilter} guarantees one run per request, even on internal forwards.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final ApiKeyService apiKeyService;
    private final AppUserRepository appUserRepository;

    public ApiKeyAuthenticationFilter(ApiKeyService apiKeyService, AppUserRepository appUserRepository) {
        this.apiKeyService = apiKeyService;
        this.appUserRepository = appUserRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header != null && header.startsWith(BEARER)) {
            String apiKey = header.substring(BEARER.length()).trim();

            if (apiKeyService.looksLikeKey(apiKey)) {    // skip the DB query for obvious garbage
                appUserRepository.findByApiKeyHash(apiKeyService.hash(apiKey))
                        .filter(user -> user.isActive())  // deactivated users are treated as unknown
                        .map(AuthenticatedUser::from)
                        .ifPresent(this::authenticate);
            }
        }

        // ALWAYS continue the chain. If nobody was authenticated, Spring Security's rules
        // decide later: public URL → fine; protected URL → 401.
        chain.doFilter(request, response);
    }

    private void authenticate(AuthenticatedUser user) {
        // An "Authentication" object = principal (who) + credentials (null: key already checked)
        // + authorities (roles). Putting it in the context marks the request as logged in.
        var authentication = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
        //  └─ "var": the compiler works out the type from the right-hand side (Java 10+)
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}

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
import java.util.Optional;

/**
 * Runs BEFORE every controller and answers: "which user is this request from?"
 *
 * <pre>
 *   Authorization: Bearer pg_Xb3k...    ← API key (tools, scripts, the gateway)
 *   Authorization: Bearer pgs_Q9a...    ← dashboard session token (after email + password login)
 *        │
 *        ▼  prefix decides how to check it; both are hashed (SHA-256) and looked up
 *   found + valid + active?  → put AuthenticatedUser into the SecurityContext → request continues
 *   otherwise                → leave the context empty → Spring Security answers 401 later
 * </pre>
 *
 * <p>The filter itself never rejects a request. It only identifies the user. The access
 * RULES live in SecurityConfig. One class, one job.
 *
 * <p><b>Not a {@code @Component} on purpose.</b> Spring Boot automatically registers every Filter
 * bean with the web server, so a {@code @Component} filter would run TWICE (once by the server,
 * once inside Spring Security). SecurityConfig creates it with {@code new} instead.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final ApiKeyService apiKeyService;
    private final AppUserRepository appUserRepository;
    private final SessionService sessionService;

    public ApiKeyAuthenticationFilter(ApiKeyService apiKeyService, AppUserRepository appUserRepository,
                                      SessionService sessionService) {
        this.apiKeyService = apiKeyService;
        this.appUserRepository = appUserRepository;
        this.sessionService = sessionService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header != null && header.startsWith(BEARER)) {
            String token = header.substring(BEARER.length()).trim();
            identify(token).ifPresent(this::authenticate);
        }

        // ALWAYS continue the chain. If nobody was authenticated, Spring Security's rules
        // decide later: public URL → fine; protected URL → 401.
        chain.doFilter(request, response);
    }

    /** Check "pgs_" first: "pgs_..." does not start with "pg_", so the two can't be confused. */
    private Optional<AuthenticatedUser> identify(String token) {
        if (token.startsWith(SessionService.PREFIX)) {
            return sessionService.authenticate(token);
        }
        if (apiKeyService.looksLikeKey(token)) {    // skip the DB query for obvious garbage
            return appUserRepository.findByApiKeyHash(apiKeyService.hash(token))
                    .filter(user -> user.isActive())  // deactivated users are treated as unknown
                    .map(AuthenticatedUser::from);
        }
        return Optional.empty();
    }

    private void authenticate(AuthenticatedUser user) {
        // An "Authentication" object = principal (who) + credentials (null: already checked)
        // + authorities (roles). Putting it in the context marks the request as logged in.
        var authentication = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}

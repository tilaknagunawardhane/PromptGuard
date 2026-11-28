package com.promptguard.security;

import com.promptguard.repository.AppUserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import static com.promptguard.entity.Role.ADMIN;
import static com.promptguard.entity.Role.COMPLIANCE_OFFICER;
import static com.promptguard.entity.Role.TEAM_ADMIN;

/**
 * ALL access rules of the API in one place.
 *
 * <p>{@code @Configuration} = a class that defines beans with {@code @Bean} methods.
 * Spring calls {@link #securityFilterChain} at startup and uses the result for every request.
 *
 * <h2>Who may do what</h2>
 * <pre>
 *   URL                              EMPLOYEE  TEAM_ADMIN  COMPLIANCE  ADMIN
 *   GET  /actuator/health            public (no key needed)
 *   /swagger-ui.html, /v3/api-docs   public (API documentation)
 *   /dashboard/** (static files)     public (the data behind it is protected)
 *   POST /api/v1/auth/login          public (email + password → session token)
 *   POST /api/v1/auth/logout         any logged-in user
 *   PUT  /api/v1/me/password            ✓          ✓           ✓         ✓
 *   POST /v1/chat/completions           ✓          ✓           ✓         ✓
 *   POST /api/v1/scan                   ✓          ✓           ✓         ✓
 *   GET  /api/v1/me                     ✓          ✓           ✓         ✓
 *   GET  /api/v1/teams/**                          ✓           ✓         ✓
 *   POST /api/v1/teams                                                   ✓
 *   PUT  /api/v1/teams/{id}/budget                                       ✓
 *   GET  /api/v1/usage                             ✓*          ✓         ✓   (* own team only)
 *   /api/v1/keywords/**                                        ✓         ✓
 *   GET/PUT /api/v1/policies/**                                ✓         ✓
 *   GET  /api/v1/audit-logs                                    ✓         ✓
 *   GET  /api/v1/providers                                               ✓
 *   /api/v1/users/**                                                     ✓
 *   anything else                    denied
 * </pre>
 * Rules are checked TOP TO BOTTOM and the first match wins, so specific rules go first.
 */
@Configuration
public class SecurityConfig {

    /**
     * Content-Security-Policy for the dashboard: the browser may only load scripts, styles and
     * data from OUR server. Even if an attacker managed to inject a {@code <script>} tag (XSS),
     * the browser would refuse to run inline or third-party code. Strongest when the page has no
     * inline JavaScript at all, which is why the dashboard keeps all code in app.js.
     */
    static final String DASHBOARD_CSP = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ApiKeyService apiKeyService,
                                                   AppUserRepository appUserRepository,
                                                   SessionService sessionService,
                                                   SecurityErrorHandler errorHandler) throws Exception {
        http
                // CSRF protection defends BROWSER sessions that use cookies. Our clients send an
                // API key or session token in a header, which a malicious website can't make the
                // browser add, so CSRF doesn't apply. Even the dashboard sends its pgs_ token in a
                // header, NOT a cookie. (Turn CSRF back ON if you ever switch to cookie login.)
                .csrf(AbstractHttpConfigurer::disable)

                // Browser security headers for the dashboard pages (see DASHBOARD_CSP below).
                .headers(headers -> headers
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                request -> request.getRequestURI().startsWith("/dashboard/"),
                                new StaticHeadersWriter("Content-Security-Policy", DASHBOARD_CSP)))
                        .frameOptions(frame -> frame.deny()))

                // Stateless: no server-side session or cookie. Every request proves who it is
                // with its key. Scales easily: any server instance can handle any request.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // Turn off the login form and browser pop-up that Spring Security adds by default.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/error").permitAll()
                        // API documentation (Phase 6). Turn off in production with SWAGGER_ENABLED=false.
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // Dashboard: the static HTML/JS/CSS is public; all DATA comes from the protected API.
                        .requestMatchers(HttpMethod.GET, "/", "/dashboard", "/dashboard/**", "/favicon.ico").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/me/password").authenticated()
                        .requestMatchers(HttpMethod.POST, "/v1/chat/completions").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/scan").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/teams/**")
                            .hasAnyRole(TEAM_ADMIN.name(), COMPLIANCE_OFFICER.name(), ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/api/v1/teams").hasRole(ADMIN.name())
                        .requestMatchers(HttpMethod.PUT, "/api/v1/teams/**").hasRole(ADMIN.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/usage")
                            .hasAnyRole(TEAM_ADMIN.name(), COMPLIANCE_OFFICER.name(), ADMIN.name())
                        .requestMatchers("/api/v1/keywords/**")
                            .hasAnyRole(COMPLIANCE_OFFICER.name(), ADMIN.name())
                        .requestMatchers("/api/v1/policies/**")
                            .hasAnyRole(COMPLIANCE_OFFICER.name(), ADMIN.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit-logs/**")
                            .hasAnyRole(COMPLIANCE_OFFICER.name(), ADMIN.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/providers").hasRole(ADMIN.name())
                        .requestMatchers("/api/v1/users/**").hasRole(ADMIN.name())
                        // Deny by default: a new endpoint is locked until someone adds a rule.
                        // Forgetting a rule then causes a visible 403, not a silent security hole.
                        .anyRequest().denyAll())

                // Our filter runs before Spring's standard login filter.
                .addFilterBefore(new ApiKeyAuthenticationFilter(apiKeyService, appUserRepository, sessionService),
                        UsernamePasswordAuthenticationFilter.class)

                .exceptionHandling(e -> e
                        .authenticationEntryPoint(errorHandler)   // → 401
                        .accessDeniedHandler(errorHandler));      // → 403

        return http.build();
    }
}

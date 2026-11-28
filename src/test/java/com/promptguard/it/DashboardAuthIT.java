package com.promptguard.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dashboard login end to end: real BCrypt, real sessions table, real security filter,
 * and the static dashboard files with their security headers.
 */
class DashboardAuthIT extends IntegrationTestBase {

    @Test
    void setPasswordWithApiKeyThenLoginUseSessionAndLogout() throws Exception {
        Employee emp = newEmployee("100");
        String email = parse(call(HttpMethod.GET, "/api/v1/me", emp.apiKey(), null)).get("email").asText();

        // 1. first password, set with the API key
        assertThat(call(HttpMethod.PUT, "/api/v1/me/password", emp.apiKey(),
                "{\"newPassword\":\"a-strong-password-1\"}").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // 2. login → session token
        ResponseEntity<String> login = call(HttpMethod.POST, "/api/v1/auth/login", null,
                "{\"email\":\"" + email.toUpperCase() + "\",\"password\":\"a-strong-password-1\"}");
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = parse(login);
        String token = body.get("token").asText();
        assertThat(token).startsWith("pgs_");
        assertThat(body.at("/user/role").asText()).isEqualTo("EMPLOYEE");

        // 3. the session token works for API calls AND the gateway
        assertThat(call(HttpMethod.GET, "/api/v1/me", token, null).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chat(token, "{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        // 4. logout → the same token is dead immediately (that's why sessions live in the DB)
        assertThat(call(HttpMethod.POST, "/api/v1/auth/logout", token, null).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(call(HttpMethod.GET, "/api/v1/me", token, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void wrongPasswordAndUnknownEmailLookIdentical() throws Exception {
        Employee emp = newEmployee("100");
        String email = parse(call(HttpMethod.GET, "/api/v1/me", emp.apiKey(), null)).get("email").asText();
        call(HttpMethod.PUT, "/api/v1/me/password", emp.apiKey(), "{\"newPassword\":\"a-strong-password-1\"}");

        ResponseEntity<String> wrongPassword = call(HttpMethod.POST, "/api/v1/auth/login", null,
                "{\"email\":\"" + email + "\",\"password\":\"nope-nope-nope\"}");
        ResponseEntity<String> unknownEmail = call(HttpMethod.POST, "/api/v1/auth/login", null,
                "{\"email\":\"ghost-" + unique() + "@acme.com\",\"password\":\"nope-nope-nope\"}");

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(parse(wrongPassword).get("message").asText())
                .isEqualTo(parse(unknownEmail).get("message").asText())
                .isEqualTo("Invalid email or password");
    }

    @Test
    void bruteForceIsThrottledAfterFiveAttempts() {
        String email = "target-" + unique() + "@acme.com";
        String body = "{\"email\":\"" + email + "\",\"password\":\"guess-guess-1\"}";
        for (int i = 0; i < 5; i++) {
            assertThat(call(HttpMethod.POST, "/api/v1/auth/login", null, body).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        ResponseEntity<String> sixth = call(HttpMethod.POST, "/api/v1/auth/login", null, body);
        assertThat(sixth.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(sixth.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    @Test
    void dashboardIsServedWithAStrictContentSecurityPolicy() {
        ResponseEntity<String> page = call(HttpMethod.GET, "/dashboard/", null, null);
        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page.getBody()).contains("PromptGuard Dashboard").contains("app.js").doesNotContain("onclick=");
        assertThat(page.getHeaders().getFirst("Content-Security-Policy"))
                .contains("script-src 'self'").contains("frame-ancestors 'none'");

        ResponseEntity<String> script = call(HttpMethod.GET, "/dashboard/app.js", null, null);
        assertThat(script.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(script.getBody()).contains("/api/v1/auth/login");
    }
}

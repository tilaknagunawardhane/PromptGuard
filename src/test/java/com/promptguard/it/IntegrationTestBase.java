package com.promptguard.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

/**
 * Base class for INTEGRATION tests: the WHOLE application, started for real, talking to a REAL
 * PostgreSQL and a REAL Redis.
 *
 * <h2>Unit tests vs integration tests</h2>
 * <pre>
 *   unit test (*Test.java)          integration test (*IT.java)
 *   one class, fakes around it      every layer + real database + real Redis + real HTTP
 *   milliseconds, no Docker         seconds, needs Docker
 *   "is my logic right?"            "do the pieces actually work TOGETHER?"
 * </pre>
 * Several bugs in earlier phases (a JPQL query, a stale updatedAt after flush, config not
 * reaching the container) could only be found by running the real thing. These tests run the
 * real thing automatically, on every build.
 *
 * <h2>Testcontainers</h2>
 * Starts throwaway Docker containers for the test and deletes them afterwards. Every run gets a
 * fresh, empty database: no leftovers, no "works on my machine".
 * {@code @ServiceConnection} tells Spring Boot "connect to THIS container", so we don't have to
 * copy host/port/password into properties ourselves.
 *
 * <p>The containers are declared in a {@code @TestConfiguration} as beans, so ONE pair of containers
 * and ONE Spring context are shared by all IT classes (Spring caches the context). Much faster
 * than starting new containers per class.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,   // real server on a free port
        properties = {
                "promptguard.redis.enabled=true",
                "promptguard.bootstrap.admin-api-key=" + IntegrationTestBase.ADMIN_KEY,
                "promptguard.rate-limit.requests-per-minute=1000",
                "promptguard.ai.routing=mock"
        })
@Import(IntegrationTestBase.Containers.class)
public abstract class IntegrationTestBase {

    /** Test-only admin key, created by AdminBootstrap on the fresh database. */
    static final String ADMIN_KEY = "pg_integration_test_admin_key_0001";

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));
        }

        /** name = "redis" tells @ServiceConnection which kind of service this generic container is. */
        @Bean
        @ServiceConnection(name = "redis")
        GenericContainer<?> redis() {
            return new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
        }
    }

    /** An HTTP client pointed at the running test server (auto-configured by RANDOM_PORT). */
    @Autowired
    protected TestRestTemplate http;

    @Autowired
    protected ObjectMapper json;

    // ---------------- helpers shared by all integration tests ----------------

    /** Send a request; never throws on 4xx/5xx, so tests can assert on error responses too. */
    protected ResponseEntity<String> call(HttpMethod method, String path, String apiKey, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (apiKey != null) {
            headers.setBearerAuth(apiKey);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    protected JsonNode parse(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody());
    }

    /** Unique suffix so tests never collide on unique names/emails in the shared database. */
    protected static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Creates a team + an employee in it, and returns the employee's API key. */
    protected Employee newEmployee(String budget) throws Exception {
        String suffix = unique();
        JsonNode team = parse(call(HttpMethod.POST, "/api/v1/teams", ADMIN_KEY,
                "{\"name\":\"Team " + suffix + "\",\"monthlyBudgetUsd\":" + budget + "}"));
        JsonNode created = parse(call(HttpMethod.POST, "/api/v1/users", ADMIN_KEY,
                "{\"email\":\"emp-" + suffix + "@acme.com\",\"fullName\":\"Emp " + suffix
                        + "\",\"role\":\"EMPLOYEE\",\"teamId\":" + team.get("id").asLong() + "}"));
        return new Employee(created.get("user").get("id").asLong(), team.get("id").asLong(),
                created.get("apiKey").asText());
    }

    protected record Employee(long userId, long teamId, String apiKey) {
    }

    protected ResponseEntity<String> chat(String apiKey, String body) {
        return call(HttpMethod.POST, "/v1/chat/completions", apiKey, body);
    }
}

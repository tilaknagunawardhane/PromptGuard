package com.promptguard.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.gateway.AuditEntry;
import com.promptguard.gateway.AuditService;
import com.promptguard.gateway.provider.AiResponse;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Things only a REAL PostgreSQL can prove: migrations, JPQL queries, SUMs, flush timing.
 * Mocked repositories in unit tests can't catch a wrong query; these tests can.
 */
class DatabaseIT extends IntegrationTestBase {

    @Autowired
    private Flyway flyway;

    @Autowired
    private AuditService auditService;

    @Test
    void allMigrationsAppliedOnAFreshDatabase() {
        // Spring started successfully with ddl-auto=validate, so entities match the tables.
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("4");
        assertThat(flyway.info().applied()).hasSize(4);
    }

    @Test
    void usageReportsRunTheirGroupByQueriesOnPostgres() throws Exception {
        Employee emp = newEmployee("100");
        chat(emp.apiKey(), "{\"messages\":[{\"role\":\"user\",\"content\":\"hello\"}]}");
        chat(emp.apiKey(), "{\"messages\":[{\"role\":\"user\",\"content\":\"card 4111 1111 1111 1111\"}]}");

        for (String groupBy : new String[]{"TEAM", "USER", "MODEL"}) {
            ResponseEntity<String> response = call(HttpMethod.GET,
                    "/api/v1/usage?groupBy=" + groupBy + "&teamId=" + emp.teamId(), ADMIN_KEY, null);
            assertThat(response.getStatusCode()).as(groupBy).isEqualTo(HttpStatus.OK);
            JsonNode totals = parse(response).get("totals");
            assertThat(totals.get("requests").asLong()).as(groupBy).isEqualTo(2);
            assertThat(totals.get("blockedRequests").asLong()).as(groupBy).isEqualTo(1);
        }
    }

    @Test
    void teamBudgetIsEnforcedFromRealSpending() throws Exception {
        Employee emp = newEmployee("0.01");   // one cent budget
        // Simulate earlier spending of 2 cents for this team (the mock AI itself costs $0)
        auditService.record(new AuditEntry(emp.userId(), emp.teamId(), RequestOutcome.COMPLETED,
                PolicyAction.ALLOW, "[user] earlier request", 0, "mock", "test",
                new AiResponse("ok", "test", 1, 1, "stop"), new BigDecimal("0.02"), 1, null, 0, false));

        ResponseEntity<String> response = chat(emp.apiKey(), "{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(parse(response).at("/error/type").asText()).isEqualTo("insufficient_quota");

        JsonNode budget = parse(call(HttpMethod.GET, "/api/v1/teams/" + emp.teamId() + "/budget", ADMIN_KEY, null));
        assertThat(budget.get("percentUsed").decimalValue()).isEqualByComparingTo("200.00");
    }

    /** The Phase 2 bug (stale updatedAt before flush), now guarded automatically. */
    @Test
    void policyUpdateReturnsAFreshTimestamp() throws Exception {
        Instant before = Instant.now();
        try {
            JsonNode updated = parse(call(HttpMethod.PUT, "/api/v1/policies/PHONE", ADMIN_KEY,
                    "{\"action\":\"ALLOW\",\"enabled\":true}"));
            assertThat(Instant.parse(updated.get("updatedAt").asText())).isAfterOrEqualTo(before);
        } finally {   // always restore the shared default rule, even if the assertion fails
            call(HttpMethod.PUT, "/api/v1/policies/PHONE", ADMIN_KEY, "{\"action\":\"MASK\",\"enabled\":true}");
        }
    }
}

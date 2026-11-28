package com.promptguard.security;

import com.promptguard.controller.MeController;
import com.promptguard.controller.PolicyController;
import com.promptguard.controller.ScanController;
import com.promptguard.controller.UserController;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.policy.PolicyService;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.service.ScanService;
import com.promptguard.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the ACCESS RULES only: who gets 200, 401 or 403.
 *
 * <p>The real security pieces are loaded (SecurityConfig, the filter, ApiKeyService, the error
 * handler). Everything behind the controllers is replaced with {@code @MockitoBean} fakes,
 * because here we only care whether the request gets THROUGH, not what the service returns.
 *
 * <p>{@code @MockitoBean} = "put a Mockito mock into the Spring context instead of the real bean".
 */
@WebMvcTest(controllers = {ScanController.class, PolicyController.class, UserController.class, MeController.class})
@Import({SecurityConfig.class, SecurityErrorHandler.class, ApiKeyService.class})
class SecurityRulesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApiKeyService apiKeyService;

    @MockitoBean
    private AppUserRepository userRepository;
    @MockitoBean
    private com.promptguard.security.SessionService sessionService;   // the auth filter needs it since the dashboard login was added
    @MockitoBean
    private AuthService authService;   // MeController needs it (password change)
    @MockitoBean
    private ScanService scanService;
    @MockitoBean
    private PolicyService policyService;
    @MockitoBean
    private UserService userService;

    // One key per role. Generated fresh for each test run, so no secrets live in the code.
    private String employeeKey;
    private String complianceKey;
    private String adminKey;
    private String deactivatedKey;

    @BeforeEach
    void setUp() {
        when(userRepository.findByApiKeyHash(anyString())).thenReturn(Optional.empty());   // default: unknown
        employeeKey = registerUser(Role.EMPLOYEE, true);
        complianceKey = registerUser(Role.COMPLIANCE_OFFICER, true);
        adminKey = registerUser(Role.ADMIN, true);
        deactivatedKey = registerUser(Role.ADMIN, false);
        when(policyService.listRules()).thenReturn(List.of());
        when(userService.listUsers()).thenReturn(List.of());
    }

    /** Teach the fake repository: "the hash of this new key belongs to a user with this role". */
    private String registerUser(Role role, boolean active) {
        String key = apiKeyService.generateKey();
        AppUser user = new AppUser(role.name().toLowerCase() + "@acme.com", role.name(), role, null);
        user.setActive(active);
        when(userRepository.findByApiKeyHash(apiKeyService.hash(key))).thenReturn(Optional.of(user));
        return key;
    }

    private static String bearer(String key) {
        return "Bearer " + key;
    }

    // ---------- 401: not authenticated ----------

    @Test
    void noKeyGives401WithJsonError() throws Exception {
        mockMvc.perform(get("/api/v1/policies"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Authorization: Bearer")));
    }

    @Test
    void unknownKeyGives401() throws Exception {
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(apiKeyService.generateKey())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbageHeaderGives401() throws Exception {
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deactivatedUserGives401() throws Exception {
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(deactivatedKey)))
                .andExpect(status().isUnauthorized());
    }

    // ---------- dashboard session tokens ----------

    @Test
    void dashboardSessionTokenWorksLikeAnApiKeyWithTheSameRoleRules() throws Exception {
        when(sessionService.authenticate("pgs_valid_session"))
                .thenReturn(Optional.of(new AuthenticatedUser(9L, "c@acme.com", Role.COMPLIANCE_OFFICER, null)));

        mockMvc.perform(get("/api/v1/policies").header(HttpHeaders.AUTHORIZATION, bearer("pgs_valid_session")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer("pgs_valid_session")))
                .andExpect(status().isForbidden());   // same role rules as API keys
        mockMvc.perform(get("/api/v1/policies").header(HttpHeaders.AUTHORIZATION, bearer("pgs_unknown")))
                .andExpect(status().isUnauthorized());
    }

    // ---------- role rules ----------

    @Test
    void employeeCanScan() throws Exception {
        mockMvc.perform(post("/api/v1/scan").header(HttpHeaders.AUTHORIZATION, bearer(employeeKey))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void employeeCannotReadPolicies() throws Exception {
        mockMvc.perform(get("/api/v1/policies").header(HttpHeaders.AUTHORIZATION, bearer(employeeKey)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void complianceOfficerCanReadPoliciesButNotUsers() throws Exception {
        mockMvc.perform(get("/api/v1/policies").header(HttpHeaders.AUTHORIZATION, bearer(complianceKey)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(complianceKey)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanManageUsers() throws Exception {
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(adminKey)))
                .andExpect(status().isOk());
    }

    @Test
    void onlyAdminCanCreateTeams() throws Exception {
        mockMvc.perform(post("/api/v1/teams").header(HttpHeaders.AUTHORIZATION, bearer(complianceKey))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAuditLogs() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs").header(HttpHeaders.AUTHORIZATION, bearer(employeeKey)))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotSeeUsageOrManageKeywords() throws Exception {
        mockMvc.perform(get("/api/v1/usage").header(HttpHeaders.AUTHORIZATION, bearer(employeeKey)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/keywords").header(HttpHeaders.AUTHORIZATION, bearer(employeeKey)))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyAdminCanChangeBudgets() throws Exception {
        mockMvc.perform(put("/api/v1/teams/1/budget").header(HttpHeaders.AUTHORIZATION, bearer(complianceKey))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyBudgetUsd\": 1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownUrlsAreDeniedEvenForAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/secret-new-endpoint").header(HttpHeaders.AUTHORIZATION, bearer(adminKey)))
                .andExpect(status().isForbidden());
    }
}

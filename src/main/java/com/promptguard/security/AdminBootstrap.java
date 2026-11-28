package com.promptguard.security;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Solves the chicken-and-egg problem: creating users needs an ADMIN key, but on a fresh
 * database there are no users at all.
 *
 * <p>{@code ApplicationRunner}: Spring calls {@link #run} once, right after startup.
 * If no ADMIN exists, we create one:
 * <ul>
 *   <li>If the setting {@code promptguard.bootstrap.admin-api-key} (env var
 *       {@code BOOTSTRAP_ADMIN_API_KEY}) is set, that key is used. Good for automated setups.</li>
 *   <li>Otherwise a random key is generated and printed ONCE in the log.</li>
 * </ul>
 * On every later startup an admin already exists, so this does nothing.
 *
 * <p>Printing a secret to the log is acceptable only because it happens once, on a fresh
 * install, and the key should be rotated afterwards. Production setups use the env var.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    static final String ADMIN_EMAIL = "admin@promptguard.local";

    private final AppUserRepository userRepository;
    private final ApiKeyService apiKeyService;
    private final String configuredKey;
    private final PasswordEncoder passwordEncoder;
    private final String configuredPassword;

    /**
     * {@code @Value("${...:}")} injects a setting from application.yml. The ":" with nothing
     * after it means "default to an empty string if not set".
     */
    public AdminBootstrap(AppUserRepository userRepository, ApiKeyService apiKeyService,
                          @Value("${promptguard.bootstrap.admin-api-key:}") String configuredKey,
                          PasswordEncoder passwordEncoder,
                          @Value("${promptguard.bootstrap.admin-password:}") String configuredPassword) {
        this.userRepository = userRepository;
        this.apiKeyService = apiKeyService;
        this.configuredKey = configuredKey;
        this.passwordEncoder = passwordEncoder;
        this.configuredPassword = configuredPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(Role.ADMIN)) {
            setInitialDashboardPassword();   // existing installs: give the admin a first password
            return;
        }

        boolean useConfigured = !configuredKey.isBlank();
        if (useConfigured && !apiKeyService.looksLikeKey(configuredKey)) {
            // Fail fast: refuse to start with a bad setting rather than run insecurely.
            throw new IllegalStateException("BOOTSTRAP_ADMIN_API_KEY must start with '"
                    + ApiKeyService.PREFIX + "' and be at least 20 characters");
        }
        String apiKey = useConfigured ? configuredKey : apiKeyService.generateKey();

        AppUser admin = new AppUser(ADMIN_EMAIL, "Bootstrap Admin", Role.ADMIN, null);
        admin.setApiKeyHash(apiKeyService.hash(apiKey));
        userRepository.save(admin);
        setInitialDashboardPassword();

        if (useConfigured) {
            log.warn("Created bootstrap admin {} with the configured API key.", ADMIN_EMAIL);
        } else {
            log.warn("""

                    ==================================================================
                      Created bootstrap admin: {}
                      API key (shown ONCE, copy it now):
                      {}
                      Use it as:  Authorization: Bearer <key>
                    ==================================================================""",
                    ADMIN_EMAIL, apiKey);
        }
    }

    /**
     * If BOOTSTRAP_ADMIN_PASSWORD is set and the bootstrap admin has NO password yet, set it.
     * Never overwrites an existing password: once the admin changes it in the dashboard, the
     * .env value is ignored (and should be removed).
     */
    private void setInitialDashboardPassword() {
        if (configuredPassword.isBlank()) {
            return;
        }
        if (configuredPassword.length() < 10) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD must be at least 10 characters");
        }
        userRepository.findByEmailIgnoreCase(ADMIN_EMAIL)
                .filter(admin -> admin.getPasswordHash() == null)
                .ifPresent(admin -> {
                    admin.setPasswordHash(passwordEncoder.encode(configuredPassword));
                    log.warn("Set the bootstrap admin's initial dashboard password from BOOTSTRAP_ADMIN_PASSWORD.");
                });
    }
}

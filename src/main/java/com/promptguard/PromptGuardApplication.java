package com.promptguard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * The starting point of the whole application.
 *
 * <p>{@code @SpringBootApplication} turns on three things:
 * <ol>
 *   <li><b>Component scanning</b>: finds every class in {@code com.promptguard} (and sub-packages)
 *       marked {@code @RestController}, {@code @Service}, {@code @Repository}... and creates one object
 *       ("bean") of each.</li>
 *   <li><b>Auto-configuration</b>: sees we have Spring Web + JPA + PostgreSQL on the classpath and
 *       sets up a web server and a database connection automatically.</li>
 *   <li><b>Configuration</b>: this class may define extra beans if needed.</li>
 * </ol>
 */
@SpringBootApplication(
        // Spring Security normally creates a default user "user" with a random password and
        // prints it at startup. We authenticate with API keys instead, so turn that off.
        exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan   // find @ConfigurationProperties records (e.g. AiProperties) and bind the YAML into them
public class PromptGuardApplication {

    public static void main(String[] args) {
        // Starts Spring: creates all beans, runs Flyway migrations, starts Tomcat on port 8080.
        SpringApplication.run(PromptGuardApplication.class, args);
    }
}

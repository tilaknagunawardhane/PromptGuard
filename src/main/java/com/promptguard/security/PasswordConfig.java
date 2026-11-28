package com.promptguard.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * BCrypt for PASSWORDS (API keys use SHA-256, see ApiKeyService for why they differ).
 *
 * <p>BCrypt is designed for weak, human-chosen secrets:
 * <ul>
 *   <li><b>Slow on purpose</b>: strength 12 = 2¹² rounds, roughly 0.2 s per hash. Nothing for one
 *       login, but an attacker who stole the database can only try a few guesses per second per
 *       CPU core instead of billions.</li>
 *   <li><b>Salted</b>: a random salt is stored inside each hash, so two users with the same password
 *       get different hashes, and precomputed "rainbow tables" are useless.</li>
 * </ul>
 * The hash looks like {@code $2a$12$<22-char salt><31-char hash>}: algorithm, cost, salt and hash in one string.
 */
@Configuration
public class PasswordConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}

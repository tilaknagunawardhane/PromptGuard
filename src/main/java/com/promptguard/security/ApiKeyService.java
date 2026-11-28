package com.promptguard.security;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Creates API keys and turns them into hashes for storage.
 *
 * <h2>Why we never store the key itself</h2>
 * If the database leaked, plain keys would let an attacker act as every user.
 * We store only a HASH: a one-way fingerprint. From the hash you can't get the key back,
 * but the same key always produces the same hash, so we can still check a key by hashing it.
 *
 * <h2>Why SHA-256 here and not BCrypt (which is used for passwords)?</h2>
 * <ul>
 *   <li><b>Passwords</b> are chosen by humans and often weak ("summer2026"). BCrypt is
 *       deliberately SLOW and adds a random salt, so guessing millions of passwords is impractical.</li>
 *   <li><b>Our API keys</b> are 256 bits of pure randomness. There's nothing to guess:
 *       trying every key would take longer than the age of the universe, even with a fast hash.</li>
 *   <li>BCrypt's random salt means the same key gives a DIFFERENT hash each time, so we couldn't
 *       find the user with {@code WHERE api_key_hash = ?}. We'd have to BCrypt-check every user
 *       on every request. SHA-256 is deterministic and fast, so one indexed lookup is enough.</li>
 * </ul>
 * This is the same approach GitHub and Stripe describe for their tokens.
 */
@Service
public class ApiKeyService {

    /** Prefix makes keys recognizable (in logs, in secret scanners) and easy to tell apart. */
    public static final String PREFIX = "pg_";

    private static final int KEY_BYTES = 32;   // 32 bytes = 256 bits of randomness

    /**
     * SecureRandom = cryptographically strong random numbers (unpredictable).
     * Never use {@code java.util.Random} for secrets: its output can be predicted.
     * SecureRandom is thread-safe, so one shared instance is fine.
     */
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * @return a new key like {@code pg_Xb3k...} (shown to the user ONCE, never stored)
     */
    public String generateKey() {
        return generateToken(PREFIX);
    }

    /**
     * A random secret with the given prefix: {@code pg_} for API keys, {@code pgs_} for
     * dashboard sessions (the prefix tells the auth filter which kind it is).
     */
    public String generateToken(String prefix) {
        byte[] bytes = new byte[KEY_BYTES];
        secureRandom.nextBytes(bytes);   // fill the array with random bytes
        // Base64 URL-safe encoding turns bytes into text using A-Z a-z 0-9 - _ (no + / =),
        // so the key is safe in headers, URLs and JSON.
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * @return the SHA-256 hash of the key as 64 hex characters
     */
    public String hash(String apiKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(apiKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);   // bytes → "3f9a0c..." (Java 17+)
        } catch (NoSuchAlgorithmException e) {
            // A CHECKED exception: the compiler forces us to handle it. Every Java runtime is
            // required to support SHA-256, so this can't really happen. We wrap it in an
            // unchecked exception instead of adding "throws" to every caller.
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** Quick sanity check before hashing anything: right prefix and plausible length. */
    public boolean looksLikeKey(String value) {
        return value != null && value.startsWith(PREFIX) && value.length() >= 20 && value.length() <= 200;
    }
}

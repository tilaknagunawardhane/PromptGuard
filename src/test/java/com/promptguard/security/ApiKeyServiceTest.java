package com.promptguard.security;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyServiceTest {

    private final ApiKeyService service = new ApiKeyService();

    @Test
    void generatedKeysHaveThePrefixAndEnoughLength() {
        String key = service.generateKey();

        assertThat(key).startsWith("pg_");
        assertThat(key).hasSize(3 + 43);            // 32 bytes → 43 Base64 characters (no padding)
        assertThat(key).matches("pg_[A-Za-z0-9_-]+");
        assertThat(service.looksLikeKey(key)).isTrue();
    }

    @Test
    void generatedKeysAreUnique() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            keys.add(service.generateKey());
        }
        assertThat(keys).hasSize(1000);   // a Set drops duplicates, so 1000 means no repeats
    }

    @Test
    void hashIsDeterministicAndDoesNotContainTheKey() {
        String key = service.generateKey();

        String hash1 = service.hash(key);
        String hash2 = service.hash(key);

        assertThat(hash1).isEqualTo(hash2);          // same key → same hash (so we can look it up)
        assertThat(hash1).hasSize(64).matches("[0-9a-f]+");
        assertThat(hash1).doesNotContain(key.substring(3, 10));
        assertThat(service.hash(service.generateKey())).isNotEqualTo(hash1);
    }

    @Test
    void rejectsValuesThatAreNotKeys() {
        assertThat(service.looksLikeKey(null)).isFalse();
        assertThat(service.looksLikeKey("")).isFalse();
        assertThat(service.looksLikeKey("sk-abcdefghijklmnopqrstuvwxyz")).isFalse();   // wrong prefix
        assertThat(service.looksLikeKey("pg_short")).isFalse();
    }
}

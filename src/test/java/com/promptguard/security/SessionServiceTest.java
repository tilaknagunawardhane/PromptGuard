package com.promptguard.security;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.entity.UserSession;
import com.promptguard.repository.UserSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SessionServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private UserSessionRepository repository;
    private final ApiKeyService tokens = new ApiKeyService();
    private SessionService service;
    private final AppUser user = new AppUser("a@acme.com", "A", Role.ADMIN, null);

    @BeforeEach
    void setUp() {
        repository = mock(UserSessionRepository.class);
        service = new SessionService(repository, tokens, Clock.fixed(NOW, ZoneOffset.UTC), 8);
    }

    @Test
    void createStoresOnlyTheHashAndExpiresInEightHours() {
        SessionService.NewSession created = service.create(user);

        ArgumentCaptor<UserSession> saved = ArgumentCaptor.forClass(UserSession.class);
        verify(repository).save(saved.capture());
        assertThat(created.token()).startsWith("pgs_");
        assertThat(saved.getValue().getTokenHash()).isEqualTo(tokens.hash(created.token())).isNotEqualTo(created.token());
        assertThat(created.expiresAt()).isEqualTo(NOW.plus(8, ChronoUnit.HOURS));
    }

    @Test
    void validSessionAuthenticates() {
        when(repository.findWithUserByTokenHash(anyString()))
                .thenReturn(Optional.of(new UserSession(user, "h", NOW, NOW.plusSeconds(60))));

        assertThat(service.authenticate("pgs_abc")).hasValueSatisfying(u -> assertThat(u.email()).isEqualTo("a@acme.com"));
    }

    @Test
    void expiredSessionOrDeactivatedUserIsRejected() {
        when(repository.findWithUserByTokenHash(anyString()))
                .thenReturn(Optional.of(new UserSession(user, "h", NOW.minusSeconds(100), NOW)));   // expires exactly now
        assertThat(service.authenticate("pgs_abc")).isEmpty();

        when(repository.findWithUserByTokenHash(anyString()))
                .thenReturn(Optional.of(new UserSession(user, "h", NOW, NOW.plusSeconds(60))));
        user.setActive(false);
        assertThat(service.authenticate("pgs_abc")).isEmpty();
    }

    @Test
    void tokensWithoutTheSessionPrefixAreNotEvenLookedUp() {
        assertThat(service.authenticate("pg_an_api_key_instead")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void cleanupDeletesExpiredSessions() {
        when(repository.deleteExpired(any())).thenReturn(3);

        service.deleteExpiredSessions();

        verify(repository).deleteExpired(NOW);
    }
}

package com.promptguard.service;

import com.promptguard.dto.CreateUserRequest;
import com.promptguard.dto.UserWithApiKeyResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.repository.TeamRepository;
import com.promptguard.security.ApiKeyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTest {

    private AppUserRepository userRepository;
    private TeamRepository teamRepository;
    private final ApiKeyService apiKeyService = new ApiKeyService();   // real one: it has no dependencies
    private UserService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(AppUserRepository.class);
        teamRepository = mock(TeamRepository.class);
        service = new UserService(userRepository, teamRepository, apiKeyService);
        when(userRepository.save(any(AppUser.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void createUserStoresOnlyTheHashAndReturnsThePlainKeyOnce() {
        UserWithApiKeyResponse result = service.createUser(
                new CreateUserRequest("  Amal@ACME.com ", "Amal Perera", Role.ADMIN, null));

        // ArgumentCaptor grabs the object that was passed to save(), so we can inspect it.
        ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(saved.capture());

        assertThat(saved.getValue().getEmail()).isEqualTo("amal@acme.com");   // normalized
        assertThat(result.apiKey()).startsWith("pg_");
        assertThat(saved.getValue().getApiKeyHash())
                .isEqualTo(apiKeyService.hash(result.apiKey()))          // the hash is stored...
                .isNotEqualTo(result.apiKey());                          // ...not the key
    }

    @Test
    void employeeWithoutTeamIsRejected() {
        assertThatThrownBy(() -> service.createUser(
                new CreateUserRequest("e@acme.com", "Emp", Role.EMPLOYEE, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("teamId is required");
    }

    @Test
    void unknownTeamIsRejected() {
        when(teamRepository.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createUser(
                new CreateUserRequest("e@acme.com", "Emp", Role.EMPLOYEE, 42L)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void duplicateEmailIsRejected() {
        when(userRepository.existsByEmailIgnoreCase("taken@acme.com")).thenReturn(true);

        assertThatThrownBy(() -> service.createUser(
                new CreateUserRequest("taken@acme.com", "X", Role.ADMIN, null)))
                .isInstanceOf(DuplicateResourceException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void adminCannotDeactivateThemselves() {
        assertThatThrownBy(() -> service.deactivate(7L, 7L))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void rotatingTheKeyReplacesTheStoredHash() {
        AppUser user = new AppUser("a@acme.com", "A", Role.ADMIN, null);
        user.setApiKeyHash("old-hash");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        UserWithApiKeyResponse result = service.rotateApiKey(1L);

        assertThat(user.getApiKeyHash()).isEqualTo(apiKeyService.hash(result.apiKey())).isNotEqualTo("old-hash");
    }
}

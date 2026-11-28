package com.promptguard.service;

import com.promptguard.dto.CreateUserRequest;
import com.promptguard.dto.UserResponse;
import com.promptguard.dto.UserWithApiKeyResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.entity.Team;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.repository.TeamRepository;
import com.promptguard.security.ApiKeyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * User management: create users, issue/rotate API keys, deactivate.
 */
@Service
public class UserService {

    /** Roles that work inside one team, so they must have a team. */
    private static final Set<Role> TEAM_ROLES = Set.of(Role.EMPLOYEE, Role.TEAM_ADMIN);

    private final AppUserRepository userRepository;
    private final TeamRepository teamRepository;
    private final ApiKeyService apiKeyService;

    public UserService(AppUserRepository userRepository, TeamRepository teamRepository,
                       ApiKeyService apiKeyService) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.apiKeyService = apiKeyService;
    }

    /**
     * Creates a user and their first API key.
     *
     * @return the user + the plain key (the only time it is ever visible)
     */
    @Transactional
    public UserWithApiKeyResponse createUser(CreateUserRequest request) {
        // Normalize: "Amal@ACME.com " and "amal@acme.com" are the same address.
        // Locale.ROOT: lower-casing must not depend on the server's language settings
        // (in Turkish, "I".toLowerCase() is "ı", not "i").
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("A user with email '" + email + "' already exists");
        }

        Team team = resolveTeam(request.role(), request.teamId());

        AppUser user = new AppUser(email, request.fullName().trim(), request.role(), team);
        String apiKey = apiKeyService.generateKey();
        user.setApiKeyHash(apiKeyService.hash(apiKey));   // store ONLY the hash

        AppUser saved = userRepository.save(user);
        return UserWithApiKeyResponse.of(UserResponse.from(saved), apiKey);
    }

    /** Business rule that needs two fields + the database. */
    private Team resolveTeam(Role role, Long teamId) {
        if (teamId == null) {
            if (TEAM_ROLES.contains(role)) {
                throw new InvalidRequestException("teamId is required for role " + role);
            }
            return null;   // ADMIN / COMPLIANCE_OFFICER may have no team
        }
        return teamRepository.findById(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("Team", teamId));
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return userRepository.findAllByOrderByIdAsc().stream()   // users + teams in one query
                .map(UserResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(Long id) {
        return UserResponse.from(findUser(id));
    }

    /**
     * Issue a NEW key; the old one stops working immediately (its hash is overwritten).
     * Use when a key was lost or leaked.
     */
    @Transactional
    public UserWithApiKeyResponse rotateApiKey(Long id) {
        AppUser user = findUser(id);
        String apiKey = apiKeyService.generateKey();
        user.setApiKeyHash(apiKeyService.hash(apiKey));   // dirty checking saves this automatically
        return UserWithApiKeyResponse.of(UserResponse.from(user), apiKey);
    }

    /**
     * Soft delete: the user can no longer authenticate, but the row stays, because their
     * audit logs still point to it. Deleting it would break the audit trail.
     *
     * @param currentUserId the admin making the request: you can't lock yourself out
     */
    @Transactional
    public UserResponse deactivate(Long id, Long currentUserId) {
        if (id.equals(currentUserId)) {   // Long is an object: compare with equals(), not ==
            throw new InvalidRequestException("You cannot deactivate your own account");
        }
        AppUser user = findUser(id);
        user.setActive(false);
        return UserResponse.from(user);
    }

    private AppUser findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }
}

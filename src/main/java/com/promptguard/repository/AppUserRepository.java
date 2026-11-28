package com.promptguard.repository;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Database access for {@link AppUser}. */
@Repository
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    /** Used by the API-key login in Phase 2. */
    Optional<AppUser> findByApiKeyHash(String apiKeyHash);

    /** "Team_Id" walks the relationship: WHERE team_id = ? */
    List<AppUser> findByTeam_Id(Long teamId);

    /** Used at startup: "is there any admin yet?" */
    boolean existsByRole(Role role);

    /**
     * Load users AND their teams in ONE query. Without this, listing 100 users would run
     * 1 query for the users + 100 queries for their teams (the famous "N+1 problem").
     * {@code @EntityGraph} tells Hibernate to JOIN the team in the same SELECT.
     */
    @EntityGraph(attributePaths = "team")
    List<AppUser> findAllByOrderByIdAsc();
}

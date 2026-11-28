package com.promptguard.repository;

import com.promptguard.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Database access for {@link AppUser}. Used from Phase 2. */
@Repository
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    /** Used by the API-key login in Phase 2. */
    Optional<AppUser> findByApiKeyHash(String apiKeyHash);

    /** "Team_Id" walks the relationship: WHERE team_id = ? */
    List<AppUser> findByTeam_Id(Long teamId);
}

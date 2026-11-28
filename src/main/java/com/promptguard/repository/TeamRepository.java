package com.promptguard.repository;

import com.promptguard.entity.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Database access for {@link Team}.
 *
 * <p>This is only an INTERFACE: we never write the class that implements it.
 * At startup, Spring Data generates the implementation for us.
 *
 * <p>{@code JpaRepository<Team, Long>} means "repository for Team entities whose ID is a Long".
 * By extending it we inherit ready-made methods:
 * {@code save(team)}, {@code findById(id)}, {@code findAll()}, {@code deleteById(id)}, {@code count()}...
 */
@Repository
public interface TeamRepository extends JpaRepository<Team, Long> {

    /**
     * Spring reads the METHOD NAME and writes the SQL:
     * "existsBy" + "Name" + "IgnoreCase"  →
     * {@code SELECT COUNT(*) > 0 FROM teams WHERE LOWER(name) = LOWER(?)}
     */
    boolean existsByNameIgnoreCase(String name);

    /** {@code SELECT * FROM teams WHERE LOWER(name) = LOWER(?)}: may find nothing, hence Optional. */
    Optional<Team> findByNameIgnoreCase(String name);
}

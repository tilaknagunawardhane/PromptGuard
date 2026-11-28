package com.promptguard.service;

import com.promptguard.dto.CreateTeamRequest;
import com.promptguard.dto.TeamResponse;
import com.promptguard.entity.Team;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.TeamRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Business logic for teams. "The brain" layer.
 *
 * <p>Takes DTOs from the controller, applies the rules, talks to the repository,
 * and returns DTOs. It never deals with HTTP (no status codes, no URLs): that's
 * the controller's job. So this class could be reused from a CLI or a scheduled job too.
 */
@Service   // Spring creates ONE TeamService object at startup and injects it where needed
public class TeamService {

    // final: assigned once in the constructor, can never be replaced afterwards.
    private final TeamRepository teamRepository;

    /**
     * Constructor injection: Spring sees this constructor needs a TeamRepository,
     * finds the one it generated, and passes it in. We never call "new TeamService(...)" ourselves.
     * (In unit tests we DO call it ourselves and pass in a fake repository.)
     */
    public TeamService(TeamRepository teamRepository) {
        this.teamRepository = teamRepository;
    }

    /**
     * Creates a team.
     *
     * <p>{@code @Transactional}: everything in this method runs in ONE database transaction.
     * If an exception is thrown halfway, all database changes are rolled back (all or nothing).
     *
     * @throws DuplicateResourceException if a team with the same name (any letter case) exists
     */
    @Transactional
    public TeamResponse createTeam(CreateTeamRequest request) {
        String name = request.name().trim();   // records: accessor is name(), not getName()

        // Business rule: team names are unique, ignoring case ("Sales" == "sales").
        if (teamRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("A team named '" + name + "' already exists");
        }

        Team team = new Team(name, request.monthlyBudgetUsd());
        Team saved = teamRepository.save(team);   // INSERT; the returned object has its new id
        return TeamResponse.from(saved);
    }

    /**
     * Returns all teams.
     * {@code readOnly = true} tells the database we won't write anything, which is a small speed-up.
     */
    @Transactional(readOnly = true)
    public List<TeamResponse> getAllTeams() {
        return teamRepository.findAll()        // List<Team>
                .stream()                      // process one by one
                .map(TeamResponse::from)       // Team → TeamResponse
                .toList();                     // back into a List<TeamResponse>
    }

    /**
     * Change a team's monthly budget. No save() needed: inside @Transactional, Hibernate notices the
     * changed field ("dirty checking") and writes it when the method ends. No @PreUpdate field
     * is involved here, so the response is already correct without flushing.
     */
    @Transactional
    public TeamResponse updateBudget(Long id, BigDecimal monthlyBudgetUsd) {
        Team team = teamRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Team", id));
        team.setMonthlyBudgetUsd(monthlyBudgetUsd);
        return TeamResponse.from(team);
    }

    /**
     * Returns one team.
     *
     * @throws ResourceNotFoundException if no team has this id
     */
    @Transactional(readOnly = true)
    public TeamResponse getTeam(Long id) {
        Team team = teamRepository.findById(id)                              // Optional<Team>
                .orElseThrow(() -> new ResourceNotFoundException("Team", id)); // empty → throw
        return TeamResponse.from(team);
    }
}

package com.promptguard.service;

import com.promptguard.dto.CreateTeamRequest;
import com.promptguard.dto.TeamResponse;
import com.promptguard.entity.Team;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.TeamRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * UNIT test for TeamService: tests the business rules only, with NO database and NO Spring.
 *
 * <p>We replace the real TeamRepository with a Mockito "mock": a fake object whose answers
 * we script ("when existsByNameIgnoreCase("Sales") is called, return true").
 * This is exactly why we used constructor injection: we can pass the fake in ourselves.
 *
 * <p>Each test follows Arrange → Act → Assert.
 */
class TeamServiceTest {

    private TeamRepository teamRepository;
    private TeamService teamService;

    @BeforeEach   // runs before EVERY test, so each test starts fresh
    void setUp() {
        teamRepository = Mockito.mock(TeamRepository.class);
        teamService = new TeamService(teamRepository);
    }

    @Test
    void createTeam_savesAndReturnsTeam_whenNameIsFree() {
        // Arrange
        when(teamRepository.existsByNameIgnoreCase("Engineering")).thenReturn(false);
        // "save" returns whatever Team it was given (first argument)
        when(teamRepository.save(any(Team.class))).thenAnswer(call -> call.getArgument(0));

        // Act: note the extra spaces, which should be trimmed
        TeamResponse result = teamService.createTeam(
                new CreateTeamRequest("  Engineering  ", new BigDecimal("500.00")));

        // Assert
        assertThat(result.name()).isEqualTo("Engineering");
        assertThat(result.monthlyBudgetUsd()).isEqualByComparingTo("500");
        verify(teamRepository).save(any(Team.class));   // save() was called once
    }

    @Test
    void createTeam_throwsDuplicate_whenNameAlreadyExists() {
        when(teamRepository.existsByNameIgnoreCase("Sales")).thenReturn(true);

        assertThatThrownBy(() ->
                teamService.createTeam(new CreateTeamRequest("Sales", BigDecimal.TEN)))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Sales");

        verify(teamRepository, never()).save(any());   // nothing was saved
    }

    @Test
    void getTeam_throwsNotFound_whenIdDoesNotExist() {
        when(teamRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamService.getTeam(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Team with id 99 not found");
    }
}

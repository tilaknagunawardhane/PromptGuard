package com.promptguard.controller;

import com.promptguard.dto.CreateTeamRequest;
import com.promptguard.dto.TeamResponse;
import com.promptguard.service.TeamService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HTTP endpoints for teams. "The receptionist" layer.
 *
 * <pre>
 *   POST /api/v1/teams        create a team      → 201 Created
 *   GET  /api/v1/teams        list all teams     → 200 OK
 *   GET  /api/v1/teams/{id}   get one team       → 200 OK, or 404 Not Found
 * </pre>
 *
 * <p>The controller is deliberately thin: read input, call the service, return output.
 * All rules live in {@link TeamService}. All errors are handled by GlobalExceptionHandler.
 *
 * <p>"v1" in the URL = API version. If we ever change the format, we add /v2 and old clients keep working.
 */
@RestController                    // handles HTTP + converts return values to JSON
@RequestMapping("/api/v1/teams")   // base URL for every method below
public class TeamController {

    private final TeamService teamService;

    public TeamController(TeamService teamService) {   // injected by Spring
        this.teamService = teamService;
    }

    /**
     * {@code @RequestBody}: Jackson converts the JSON body into a CreateTeamRequest.
     * {@code @Valid}: run the validation annotations on it BEFORE this method body runs.
     * {@code ResponseEntity}: lets us choose the status code (201 instead of the default 200).
     */
    @PostMapping
    public ResponseEntity<TeamResponse> createTeam(@Valid @RequestBody CreateTeamRequest request) {
        TeamResponse created = teamService.createTeam(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** Returning a plain object (not ResponseEntity) means status 200 OK. */
    @GetMapping
    public List<TeamResponse> getAllTeams() {
        return teamService.getAllTeams();
    }

    /** {@code @PathVariable}: takes {id} from the URL, e.g. /api/v1/teams/5 → id = 5L. */
    @GetMapping("/{id}")
    public TeamResponse getTeam(@PathVariable Long id) {
        return teamService.getTeam(id);
    }
}

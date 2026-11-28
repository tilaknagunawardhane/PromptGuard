package com.promptguard.dto;

import com.promptguard.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/v1/users}:
 * <pre>{ "email": "amal@acme.com", "fullName": "Amal Perera", "role": "EMPLOYEE", "teamId": 1 }</pre>
 *
 * @param teamId optional for ADMIN / COMPLIANCE_OFFICER, required for EMPLOYEE / TEAM_ADMIN
 *               (that rule needs two fields, so it's checked in UserService)
 */
public record CreateUserRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid email address")
        @Size(max = 255)
        String email,

        @NotBlank(message = "fullName is required")
        @Size(max = 150)
        String fullName,

        @NotNull(message = "role is required")
        Role role,

        Long teamId
) {
}

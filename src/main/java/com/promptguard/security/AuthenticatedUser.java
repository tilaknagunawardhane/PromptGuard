package com.promptguard.security;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/**
 * "Who is making this request": stored in Spring Security's SecurityContext once the API
 * key has been checked. Controllers receive it with {@code @AuthenticationPrincipal}.
 *
 * <p>Why not keep the {@link AppUser} entity there? Entities are tied to a database session.
 * Once the session closes, touching a lazy field like {@code getTeam().getName()} throws
 * {@code LazyInitializationException}. A small immutable record is safe to use anywhere.
 *
 * @param teamId may be null (e.g. the bootstrap admin has no team)
 */
public record AuthenticatedUser(Long id, String email, Role role, Long teamId) {

    public static AuthenticatedUser from(AppUser user) {
        // getTeam().getId() does NOT trigger a DB query even on a lazy relation:
        // Hibernate already knows the foreign key value.
        Long teamId = user.getTeam() == null ? null : user.getTeam().getId();
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole(), teamId);
    }

    /**
     * Spring Security checks permissions with "authorities" (strings).
     * By convention roles are prefixed with "ROLE_": hasRole("ADMIN") looks for "ROLE_ADMIN".
     */
    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}

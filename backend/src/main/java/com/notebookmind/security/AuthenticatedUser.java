package com.notebookmind.security;

import com.notebookmind.user.UserRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.security.Principal;
import java.util.Collection;
import java.util.List;

/**
 * Identite issue du JWT, placee dans le SecurityContext et injectable dans les controllers
 * via {@code @AuthenticationPrincipal}.
 */
public record AuthenticatedUser(
        String id,
        String email,
        String displayName,
        UserRole role
) implements Principal {

    @Override
    public String getName() {
        return email;
    }

    public Collection<? extends GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}

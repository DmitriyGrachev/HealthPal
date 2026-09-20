package com.fit.fitnessapp.auth.domain;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Session/JWT identity. Never contains credentials or an attached persistence entity. */
public record AuthenticatedUserPrincipal(Long userId, UUID lifecycleEpoch, String username,
                                         List<GrantedAuthority> authorities) implements IdentityUserDetails, Serializable {
    public AuthenticatedUserPrincipal {
        if (userId == null || userId <= 0) throw new IllegalArgumentException("User identity is required");
        Objects.requireNonNull(lifecycleEpoch, "Lifecycle epoch is required");
        Objects.requireNonNull(username, "Username is required");
        authorities = List.copyOf(authorities);
    }
    public static AuthenticatedUserPrincipal from(UserDetails details) {
        if (!(details instanceof IdentityUserDetails identity))
            throw new org.springframework.security.authentication.BadCredentialsException("Account identity is required");
        return new AuthenticatedUserPrincipal(identity.getId(), identity.getLifecycleEpoch(), identity.getUsername(),
                List.copyOf(identity.getAuthorities()));
    }
    @Override public Long getId() { return userId; }
    @Override public UUID getLifecycleEpoch() { return lifecycleEpoch; }
    @Override public String getUsername() { return username; }
    @Override public String getPassword() { return null; }
    @Override public List<GrantedAuthority> getAuthorities() { return authorities; }
}

package com.fit.fitnessapp.auth;

import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.Arrays;
import java.util.UUID;

final class TestIdentities {
    static final UUID EPOCH = UUID.fromString("aaaaaaaa-1111-2222-3333-444444444444");
    static long id(String name) { return switch (name) { case "admin" -> 2L; case "vip" -> 3L; default -> 1L; }; }
    static AuthenticatedUserPrincipal principal(String name, String... roles) {
        return new AuthenticatedUserPrincipal(id(name), EPOCH, name,
                Arrays.stream(roles).map(role -> (org.springframework.security.core.GrantedAuthority)new SimpleGrantedAuthority("ROLE_" + role)).toList());
    }
}

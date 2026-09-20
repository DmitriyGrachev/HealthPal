package com.fit.fitnessapp.auth.application.port.out;

import com.fit.fitnessapp.auth.domain.CurrentUserView;
import org.springframework.security.core.userdetails.UserDetails;

public interface UserAuthenticationPort {

    UserDetails loadUserByUsername(String username);

    CurrentUserView findCurrentUserByUsername(String username);

    com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal loadPrincipalByIdentity(Long userId, java.util.UUID epoch);

    CurrentUserView findCurrentUserByIdentity(Long userId, java.util.UUID epoch);

    void requireUserExists(Long userId);
}

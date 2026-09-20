package com.fit.fitnessapp.auth.application.service;

import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.auth.application.port.out.UserAuthenticationPort;
import com.fit.fitnessapp.auth.domain.CurrentUserView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CurrentUserService implements CurrentUserApi {

    private final UserAuthenticationPort userAuthenticationPort;

    private CurrentUserView getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal principal) {
            return userAuthenticationPort.findCurrentUserByIdentity(principal.userId(), principal.lifecycleEpoch());
        }

        throw new IllegalStateException("User is not authenticated");
    }

    @Override
    public CurrentUserApi.Identity getCurrentIdentity() {
        var user=getCurrentUser();
        var principal=(com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal)SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return new CurrentUserApi.Identity(user.id(),principal.lifecycleEpoch());
    }

    @Override
    public Long getCurrentUserId() {
        return getCurrentUser().id();
    }

    @Override
    public String getCurrentUserEmail() {
        return getCurrentUser().email();
    }

    @Override
    public void findUserById(Long userId) {
        userAuthenticationPort.requireUserExists(userId);
    }
}

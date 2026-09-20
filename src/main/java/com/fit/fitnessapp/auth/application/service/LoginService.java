package com.fit.fitnessapp.auth.application.service;

import com.fit.fitnessapp.auth.application.port.in.LoginUseCase;
import com.fit.fitnessapp.auth.domain.LoginRequest;
import com.fit.fitnessapp.auth.infrastructure.utils.JwtCore;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginService implements LoginUseCase {
    private final AuthenticationManager authenticationManager;
    private final JwtCore jwtCore;
    private final ObjectProvider<LocalOwnerBootstrapService> localOwners;

    @Override
    public String userLogin(LoginRequest loginRequest) {
        var localOwner = localOwners.getIfAvailable();
        if (localOwner != null) return jwtCore.generateToken(localOwner.login(loginRequest.username(), loginRequest.password()));
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(loginRequest.username(), loginRequest.password()));
        var principal = AuthenticatedUserPrincipal.from((UserDetails) authentication.getPrincipal());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        return jwtCore.generateToken(principal);
    }
}

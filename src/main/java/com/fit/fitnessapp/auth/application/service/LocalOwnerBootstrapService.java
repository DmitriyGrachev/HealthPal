package com.fit.fitnessapp.auth.application.service;

import com.fit.fitnessapp.auth.UserTimeApi;
import com.fit.fitnessapp.auth.application.port.in.RegisterUserPort;
import com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort;
import com.fit.fitnessapp.auth.domain.*;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

import static com.fit.fitnessapp.auth.domain.LocalSetupStatus.State.*;

@Service
@Profile("local")
public class LocalOwnerBootstrapService {
    private final LocalInstallationPort installations;
    private final RegisterUserPort registration;
    private final UserTimeApi userTime;
    private final AuthenticationManager authenticationManager;
    private final Validator validator;
    private final Clock clock;
    private final Long configuredOwnerId;

    public LocalOwnerBootstrapService(LocalInstallationPort installations, RegisterUserPort registration,
            UserTimeApi userTime, AuthenticationManager authenticationManager, Validator validator, Clock clock,
            @Value("${app.local.existing-owner-id:#{null}}") Long configuredOwnerId) {
        this.installations = installations; this.registration = registration; this.userTime = userTime;
        this.authenticationManager = authenticationManager; this.validator = validator; this.clock = clock;
        this.configuredOwnerId = configuredOwnerId;
    }
    @Transactional(readOnly = true)
    public LocalSetupStatus status() {
        return installations.read().map(this::status).orElseGet(() -> LocalSetupStatus.of(RECOVERY_REQUIRED));
    }
    private LocalSetupStatus status(LocalInstallationPort.Installation installation) {
        if (installation.initializedAt() != null)
            return LocalSetupStatus.of(installations.userExists(installation.ownerUserId()) ? READY : RECOVERY_REQUIRED);
        if (installation.ownerUserId() != null) return LocalSetupStatus.of(RECOVERY_REQUIRED);
        if (installations.countUsers() == 0)
            return LocalSetupStatus.of(configuredOwnerId == null ? SETUP_REQUIRED : OWNER_SELECTION_REQUIRED);
        return LocalSetupStatus.of(installations.candidateOwner(configuredOwnerId).isPresent()
                ? EXISTING_ACCOUNT_REQUIRED : OWNER_SELECTION_REQUIRED);
    }
    @Transactional
    public AuthenticatedUserPrincipal setup(LocalSetupStatus.Mode mode, String username, String password, String email, String zone) {
        var current = status(installations.lock());
        if (current.state() == READY) throw conflict("SETUP_ALREADY_COMPLETED");
        if (current.state() == RECOVERY_REQUIRED) throw conflict("OWNER_RECOVERY_REQUIRED");
        if (mode == null || !current.allowedModes().contains(mode)) throw conflict("SETUP_MODE_NOT_ALLOWED");
        AuthenticatedUserPrincipal principal;
        if (mode == LocalSetupStatus.Mode.CREATE) {
            var request = new RegisterRequest(username, password, email);
            var violations = validator.validate(request);
            if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
            if (password.getBytes(StandardCharsets.UTF_8).length > 72)
                throw new IllegalArgumentException("Password must not exceed 72 UTF-8 bytes");
            new UserTimeService().resolveIanaZoneIdStrict(zone);
            Long id = registration.registerUser(request);
            userTime.setTimeZone(id, zone);
            principal = authenticate(username.trim(), password);
            if (!id.equals(principal.userId())) throw new BadCredentialsException("Account identity changed");
        } else {
            if (email != null || zone != null) throw new IllegalArgumentException("Existing account setup only accepts login credentials");
            principal = authenticate(username, password);
            Long candidate = installations.candidateOwner(configuredOwnerId).orElseThrow(() -> conflict("SETUP_MODE_NOT_ALLOWED"));
            if (!candidate.equals(principal.userId())) throw new BadCredentialsException("Wrong login or password");
        }
        installations.bind(principal.userId(), clock.instant());
        return principal;
    }
    @Transactional(readOnly = true)
    public AuthenticatedUserPrincipal login(String username, String password) {
        var principal = authenticate(username, password);
        if (!isOwner(principal.userId())) throw new BadCredentialsException("Wrong login or password");
        return principal;
    }
    public boolean isOwner(Long userId) {
        return installations.read().filter(i -> i.initializedAt() != null && userId.equals(i.ownerUserId())).isPresent();
    }
    private AuthenticatedUserPrincipal authenticate(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank())
            throw new BadCredentialsException("Wrong login or password");
        var result = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
        return AuthenticatedUserPrincipal.from((UserDetails) result.getPrincipal());
    }
    private LocalOperationException conflict(String code) { return new LocalOperationException(code, "Local setup state has changed"); }
}

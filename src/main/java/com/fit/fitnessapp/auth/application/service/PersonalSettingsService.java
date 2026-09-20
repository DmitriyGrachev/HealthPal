package com.fit.fitnessapp.auth.application.service;

import com.fit.fitnessapp.auth.UserTimeApi;
import com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import com.fit.fitnessapp.auth.domain.LocalOperationException;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("local")
public class PersonalSettingsService {
    private final LocalInstallationPort installations;
    private final UserTimeApi userTime;
    public PersonalSettingsService(LocalInstallationPort installations, UserTimeApi userTime) {
        this.installations = installations; this.userTime = userTime;
    }
    @Transactional(readOnly = true)
    public LocalInstallationPort.Settings get(AuthenticatedUserPrincipal principal) {
        return installations.settings(principal.userId(), principal.lifecycleEpoch())
                .orElseThrow(() -> new UsernameNotFoundException("Owner identity is no longer valid"));
    }
    @Transactional
    public LocalInstallationPort.Settings update(AuthenticatedUserPrincipal principal, String zone, long expectedVersion) {
        new UserTimeService().resolveIanaZoneIdStrict(zone);
        if (zone.length() > 64 || expectedVersion < 0) throw new IllegalArgumentException("Invalid settings");
        installations.lock();
        var current = get(principal);
        String normalized = zone.trim();
        if (current.timeZone().equals(normalized)) return current;
        if (current.version() != expectedVersion)
            throw new LocalOperationException("SETTINGS_VERSION_CONFLICT", "Settings have changed; reload before saving");
        userTime.setTimeZone(principal.userId(), normalized);
        return get(principal);
    }
}

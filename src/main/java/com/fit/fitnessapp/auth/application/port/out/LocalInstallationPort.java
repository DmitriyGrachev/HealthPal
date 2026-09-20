package com.fit.fitnessapp.auth.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface LocalInstallationPort {
    record Installation(UUID installationId, Long ownerUserId, Instant initializedAt, long settingsVersion) {}
    record Settings(String timeZone, long version) {}
    Optional<Installation> read();
    Installation lock();
    long countUsers();
    Optional<Long> candidateOwner(Long configuredOwnerId);
    boolean userExists(Long userId);
    void bind(Long ownerUserId, Instant initializedAt);
    void incrementSettingsVersion(Long ownerUserId);
    Optional<Settings> settings(Long ownerUserId, UUID lifecycleEpoch);
}

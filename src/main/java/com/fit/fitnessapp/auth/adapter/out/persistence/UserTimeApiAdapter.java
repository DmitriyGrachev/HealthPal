package com.fit.fitnessapp.auth.adapter.out.persistence;

import com.fit.fitnessapp.auth.UserTimeApi;
import com.fit.fitnessapp.auth.adapter.out.persistence.entity.user.User;
import com.fit.fitnessapp.auth.adapter.out.persistence.repository.UserRepository;
import com.fit.fitnessapp.auth.application.service.UserTimeService;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

@Service
public class UserTimeApiAdapter implements UserTimeApi {

    private final UserRepository userRepository;
    private final Clock clock;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final org.springframework.beans.factory.ObjectProvider<com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort> installations;
    private final UserTimeService userTimeService = new UserTimeService();

    public UserTimeApiAdapter(UserRepository userRepository, Clock clock,
            org.springframework.jdbc.core.JdbcTemplate jdbc,
            org.springframework.beans.factory.ObjectProvider<com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort> installations) {
        this.userRepository = userRepository;
        this.clock = clock;
        this.jdbc = jdbc;
        this.installations = installations;
    }

    @Override
    public LocalDate currentDate(Long userId) {
        return userTimeService.toUserLocalDate(clock.instant(), getTimeZone(userId));
    }

    @Override
    public String getTimeZone(Long userId) {
        return findUser(userId).getTimeZone();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void setTimeZone(Long userId, String ianaTimeZone) {
        if (ianaTimeZone == null || ianaTimeZone.isBlank()) {
            throw new IllegalArgumentException("IANA timezone must not be blank");
        }
        String normalized = ianaTimeZone.trim();
        userTimeService.resolveUserZoneIdStrict(normalized);
        if (normalized.length() > 64) throw new IllegalArgumentException("Timezone is too long");
        var installation = installations.getIfAvailable();
        if (installation != null) installation.lock();
        var zones = jdbc.queryForList("SELECT time_zone FROM users WHERE id = ? FOR UPDATE", String.class, userId);
        if (zones.isEmpty()) throw new IllegalArgumentException("User not found");
        if (!normalized.equals(zones.getFirst())) {
            jdbc.update("UPDATE users SET time_zone = ? WHERE id = ?", normalized, userId);
            if (installation != null) installation.incrementSettingsVersion(userId);
        }
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    }
}

package com.fit.fitnessapp.auth.adapter.out.persistence;

import com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort;
import com.fit.fitnessapp.auth.domain.LocalOperationException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile("local")
public class LocalInstallationJdbcAdapter implements LocalInstallationPort {
    private final JdbcTemplate jdbc;
    public LocalInstallationJdbcAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public Optional<Installation> read() { return select(false); }
    @Override public Installation lock() {
        return select(true).orElseThrow(() -> new LocalOperationException("OWNER_RECOVERY_REQUIRED", "Installation metadata is missing"));
    }
    private Optional<Installation> select(boolean lock) {
        return jdbc.query("SELECT installation_id, owner_user_id, initialized_at, settings_version FROM local_installation WHERE id = 1"
                + (lock ? " FOR UPDATE" : ""), (rs, row) -> new Installation(rs.getObject(1, UUID.class),
                rs.getObject(2, Long.class), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant(), rs.getLong(4)))
                .stream().findFirst();
    }
    @Override public long countUsers() { return jdbc.queryForObject("SELECT count(*) FROM users", Long.class); }
    @Override public Optional<Long> candidateOwner(Long configuredOwnerId) {
        var ids = configuredOwnerId == null
                ? jdbc.queryForList("SELECT id FROM users ORDER BY id LIMIT 2", Long.class)
                : jdbc.queryForList("SELECT id FROM users WHERE id = ?", Long.class, configuredOwnerId);
        return ids.size() == 1 ? Optional.of(ids.getFirst()) : Optional.empty();
    }
    @Override public boolean userExists(Long id) {
        return id != null && Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE id = ?)", Boolean.class, id));
    }
    @Override public void bind(Long ownerId, Instant at) {
        int changed = jdbc.update("UPDATE local_installation SET owner_user_id = ?, initialized_at = ? WHERE id = 1 AND initialized_at IS NULL AND owner_user_id IS NULL",
                ownerId, Timestamp.from(at));
        if (changed != 1) throw new LocalOperationException("SETUP_ALREADY_COMPLETED", "Setup has already completed");
    }
    @Override public void incrementSettingsVersion(Long ownerId) {
        jdbc.update("UPDATE local_installation SET settings_version = settings_version + 1 WHERE id = 1 AND owner_user_id = ?", ownerId);
    }
    @Override public Optional<Settings> settings(Long ownerId, UUID epoch) {
        return jdbc.query("""
                SELECT u.time_zone, i.settings_version FROM local_installation i JOIN users u ON u.id = i.owner_user_id
                 WHERE i.id = 1 AND i.initialized_at IS NOT NULL AND u.id = ? AND u.lifecycle_epoch = ?
                """, (rs, row) -> new Settings(rs.getString(1), rs.getLong(2)), ownerId, epoch).stream().findFirst();
    }
}

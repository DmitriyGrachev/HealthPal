package com.fit.fitnessapp.auth.adapter.out.persistence;

import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class OwnerContextJdbcAdapter implements OwnerContextQuery {
    private final JdbcTemplate jdbc;
    public OwnerContextJdbcAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Owner read(Long owner) {
        var value = jdbc.query("SELECT id, time_zone, lifecycle_epoch FROM users WHERE id = ?",
                (rs, n) -> new Owner(rs.getLong(1), rs.getString(2), rs.getObject(3, UUID.class)), owner)
                .stream().findFirst().orElseThrow(() -> new BadCredentialsException("Owner missing"));
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUserPrincipal principal
                && (!owner.equals(principal.userId()) || !value.lifecycleEpoch().equals(principal.lifecycleEpoch())))
            throw new BadCredentialsException("Owner identity changed");
        return value;
    }
    public List<Note> notes(Long owner, Long beforeId, int limit) {
        read(owner);
        return jdbc.query("""
                SELECT id, content, related_date, created_at FROM user_notes
                WHERE user_id = ? AND id < ? ORDER BY id DESC LIMIT ?
                """, (rs, n) -> new Note(rs.getLong(1), rs.getString(2), rs.getObject(3, java.time.LocalDate.class),
                rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()), owner,
                beforeId == null ? Long.MAX_VALUE : beforeId, Math.max(1, Math.min(limit, 50)));
    }
    public Optional<Note> note(Long owner, Long id) {
        read(owner);
        return jdbc.query("SELECT id, content, related_date, created_at FROM user_notes WHERE user_id = ? AND id = ?",
                (rs, n) -> new Note(rs.getLong(1), rs.getString(2), rs.getObject(3, java.time.LocalDate.class),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()), owner, id).stream().findFirst();
    }
}

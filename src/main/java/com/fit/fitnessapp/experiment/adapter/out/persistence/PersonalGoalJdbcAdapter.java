package com.fit.fitnessapp.experiment.adapter.out.persistence;

import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.Receipt;
import com.fit.fitnessapp.experiment.application.port.out.PersonalGoalOperationRepositoryPort;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;

@Repository
public class PersonalGoalJdbcAdapter implements PersonalGoalOperationRepositoryPort, PersonalGoalQuery {
    private final JdbcTemplate jdbc;
    public PersonalGoalJdbcAdapter(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Optional<Stored> find(Long owner,UUID command) {
        return jdbc.query("SELECT * FROM experiment_command_receipts WHERE user_id=? AND aggregate_type='PERSONAL_GOAL' AND idempotency_key=?",
                (rs,n)->new Stored(rs.getString("request_fingerprint"),receipt(rs)),
                owner,command.toString()).stream().findFirst();
    }
    public void insert(Long owner,String fingerprint,Receipt r,UUID compensates) {
        jdbc.update("""
            INSERT INTO experiment_command_receipts(user_id,aggregate_type,aggregate_id,idempotency_key,
                request_fingerprint,result_version,created_at,personal_action,previous_goal_id,previous_version,compensates_command_id)
            VALUES(?,'PERSONAL_GOAL',?,?,?,?,?,?,?,?,?)
            """,owner,r.goalId(),r.commandId().toString(),fingerprint,r.afterVersion(),Timestamp.from(r.committedAt()),
                r.action(),r.previousGoalId(),r.beforeVersion(),compensates);
    }
    public List<GoalView> all(Long owner) {
        return jdbc.query("SELECT g.*,NULL::timestamptz AS valid_from,NULL::timestamptz AS valid_until,TRUE AS start_known FROM goals g WHERE user_id=? ORDER BY is_primary DESC,created_at DESC,id DESC",
                (rs,n)->view(rs,false),owner);
    }
    public List<Receipt> operations(Long owner) {
        return jdbc.query("SELECT * FROM experiment_command_receipts WHERE user_id=? AND aggregate_type='PERSONAL_GOAL' ORDER BY id DESC LIMIT 50",
                (rs,n)->receipt(rs),owner);
    }
    public History context(Long owner,Instant from,Instant until,boolean point) {
        String range=point?"p.valid_from <= ? AND (p.valid_until IS NULL OR p.valid_until > ?)"
                :"p.valid_from < ? AND (p.valid_until IS NULL OR p.valid_until > ?)";
        var values=jdbc.query("SELECT g.*,p.valid_from,p.valid_until,p.start_known,p.goal_version FROM goals g JOIN goal_primary_periods p ON p.user_id=g.user_id AND p.goal_id=g.id WHERE g.user_id=? AND "+range+" ORDER BY p.valid_from,p.id",
                (rs,n)->view(rs,true),owner,Timestamp.from(point?from:until),Timestamp.from(from));
        boolean incomplete=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM goal_primary_periods WHERE user_id=? AND NOT start_known AND valid_from>?)",
                Boolean.class,owner,Timestamp.from(from)));
        return new History(values,incomplete);
    }
    private GoalView view(ResultSet rs,boolean period)throws SQLException {
        return new GoalView(rs.getLong("id"),rs.getString("name"),rs.getString("type"),rs.getString("metric"),
                rs.getObject("target_min")==null?null:rs.getDouble("target_min"),
                rs.getObject("target_max")==null?null:rs.getDouble("target_max"),rs.getString("target_unit"),
                rs.getObject("deadline",LocalDate.class),period?"ACTIVE":rs.getString("status"),rs.getBoolean("is_primary"),
                rs.getLong(period?"goal_version":"aggregate_version"),rs.getObject("superseded_goal_id",Long.class),
                rs.getTimestamp("updated_at").toInstant(),instant(rs,"valid_from"),instant(rs,"valid_until"),rs.getBoolean("start_known"));
    }
    private Instant instant(ResultSet rs,String name)throws SQLException { var t=rs.getTimestamp(name);return t==null?null:t.toInstant(); }
    private Receipt receipt(ResultSet rs)throws SQLException {
        var command=UUID.fromString(rs.getString("idempotency_key"));
        return new Receipt(command,command,rs.getString("personal_action"),rs.getLong("aggregate_id"),
                rs.getObject("previous_goal_id",Long.class),rs.getLong("previous_version"),rs.getLong("result_version"),
                rs.getTimestamp("created_at").toInstant(),"REPLACE".equals(rs.getString("personal_action")));
    }
}

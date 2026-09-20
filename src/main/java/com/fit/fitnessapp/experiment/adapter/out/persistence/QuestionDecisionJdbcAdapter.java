package com.fit.fitnessapp.experiment.adapter.out.persistence;
import com.fit.fitnessapp.experiment.application.port.out.QuestionDecisionRepositoryPort;
import com.fit.fitnessapp.experiment.domain.QuestionDecision;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Optional;
@Repository
public class QuestionDecisionJdbcAdapter implements QuestionDecisionRepositoryPort {
    private final JdbcTemplate jdbc;
    public QuestionDecisionJdbcAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    private final RowMapper<QuestionDecision> mapper=(r,n)->new QuestionDecision(r.getLong("id"),r.getLong("user_id"),r.getLong("investigation_id"),r.getString("action_kind"),
            r.getString("action_text"),r.getString("reason"),r.getObject("decision_date",LocalDate.class),r.getString("time_zone"),r.getLong("version"),r.getObject("supersedes_decision_id",Long.class),r.getTimestamp("created_at").toInstant());
    public Optional<QuestionDecision> latest(Long owner,Long question){return jdbc.query("SELECT * FROM investigation_decisions WHERE user_id=? AND investigation_id=? ORDER BY version DESC LIMIT 1",mapper,owner,question).stream().findFirst();}
    public QuestionDecision insert(QuestionDecision d){
        Long id=jdbc.queryForObject("""
            INSERT INTO investigation_decisions(user_id,investigation_id,action_kind,action_text,reason,decision_date,time_zone,version,supersedes_decision_id,created_at)
            VALUES(?,?,?,?,?,?,?,?,?,?) RETURNING id
            """,Long.class,d.owner(),d.questionId(),d.actionKind(),d.actionText(),d.reason(),d.decisionDate(),d.timeZone(),d.version(),d.supersedesDecisionId(),Timestamp.from(d.createdAt()));
        return new QuestionDecision(id,d.owner(),d.questionId(),d.actionKind(),d.actionText(),d.reason(),d.decisionDate(),d.timeZone(),d.version(),d.supersedesDecisionId(),d.createdAt());
    }
}

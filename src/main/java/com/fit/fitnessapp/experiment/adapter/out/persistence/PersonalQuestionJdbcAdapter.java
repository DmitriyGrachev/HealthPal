package com.fit.fitnessapp.experiment.adapter.out.persistence;
import com.fit.fitnessapp.experiment.application.port.out.PersonalQuestionRepositoryPort;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.Receipt;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import com.fit.fitnessapp.experiment.application.service.QuestionJson;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;

@Repository
public class PersonalQuestionJdbcAdapter implements PersonalQuestionRepositoryPort,PersonalQuestionQuery {
    private final JdbcTemplate jdbc;
    public PersonalQuestionJdbcAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean lockOwner(Long owner,UUID epoch){return !jdbc.queryForList("SELECT id FROM users WHERE id=? AND lifecycle_epoch=? FOR UPDATE",Long.class,owner,epoch).isEmpty();}
    public Optional<StoredReceipt> receipt(Long owner,String kind,UUID id){return jdbc.query(
            "SELECT request_fingerprint,result_metadata::text FROM experiment_command_receipts WHERE user_id=? AND aggregate_type=? AND idempotency_key=?",
            (r,n)->new StoredReceipt(r.getString(1),QuestionJson.read(r.getString(2),Receipt.class)),owner,kind,id.toString()).stream().findFirst();}
    public void record(Long owner,String kind,String fingerprint,Receipt receipt){
        jdbc.update("""
            INSERT INTO experiment_command_receipts(user_id,aggregate_type,aggregate_id,idempotency_key,request_fingerprint,result_version,created_at,result_metadata)
            VALUES(?,?,?,?,?,?,?,?::jsonb)
            """,owner,kind,receipt.questionId(),receipt.commandId().toString(),fingerprint,receipt.afterVersion(),Timestamp.from(receipt.committedAt()),QuestionJson.write(receipt));
    }
    public void replaceReferences(Long owner,Long question,Long decision,List<QuestionContextReference> refs,Instant now){
        jdbc.update("DELETE FROM investigation_context_links WHERE user_id=? AND investigation_id=? AND decision_id IS NOT DISTINCT FROM ?::bigint",owner,question,decision);
        for(var ref:refs)jdbc.update("INSERT INTO investigation_context_links(id,user_id,investigation_id,decision_id,reference_key,reference,created_at) VALUES(?,?,?,?,?,?::jsonb,?)",
                UUID.randomUUID(),owner,question,decision,QuestionJson.hash(ref),QuestionJson.write(ref),Timestamp.from(now));
    }
    public List<QuestionContextReference> references(Long owner,Long question,Long decision){return jdbc.query(
            "SELECT reference::text FROM investigation_context_links WHERE user_id=? AND investigation_id=? AND decision_id IS NOT DISTINCT FROM ?::bigint ORDER BY reference_key",
            (r,n)->QuestionJson.read(r.getString(1),QuestionContextReference.class),owner,question,decision);}
    public void linkConversation(Long owner,Long question,UUID conversation,Instant now){jdbc.update(
            "INSERT INTO investigation_conversations(user_id,investigation_id,conversation_id,created_at) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",owner,question,conversation,Timestamp.from(now));}
    public List<UUID> conversations(Long owner,Long question){return jdbc.queryForList("SELECT conversation_id FROM investigation_conversations WHERE user_id=? AND investigation_id=? ORDER BY created_at,conversation_id",UUID.class,owner,question);}
    private static final String SELECT="""
        SELECT q.id,q.title,q.problem_statement,q.status,q.aggregate_version,q.created_at,q.updated_at,
            d.id AS decision_id,d.action_kind,d.action_text,d.reason,d.decision_date,d.time_zone,d.version AS decision_version,d.supersedes_decision_id,d.created_at AS decision_created_at,
            rv.id AS review_id,rv.version AS review_version,rv.due_at,rv.local_date,rv.local_time,rv.time_zone AS review_zone,rv.utc_offset,rv.decision_id AS review_decision_id
        FROM investigations q LEFT JOIN LATERAL (SELECT * FROM investigation_decisions x WHERE x.user_id=q.user_id AND x.investigation_id=q.id ORDER BY x.version DESC LIMIT 1) d ON TRUE
        LEFT JOIN investigation_reviews rv ON rv.user_id=q.user_id AND rv.investigation_id=q.id AND rv.status='SCHEDULED'
        """;
    private final RowMapper<Summary> summary=(r,n)->new Summary(r.getLong("id"),r.getString("title"),r.getString("problem_statement"),r.getString("status"),r.getLong("aggregate_version"),
            r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant(),r.getObject("decision_id")==null?null:
            new Decision(r.getLong("decision_id"),r.getLong("id"),r.getString("action_kind"),r.getString("action_text"),r.getString("reason"),r.getObject("decision_date",LocalDate.class),
                    r.getString("time_zone"),r.getLong("decision_version"),r.getObject("supersedes_decision_id",Long.class),r.getTimestamp("decision_created_at").toInstant()),
            r.getObject("review_id")==null?null:new Review(r.getLong("review_id"),r.getLong("review_version"),r.getTimestamp("due_at").toInstant(),r.getObject("local_date",LocalDate.class),
                    r.getObject("local_time",LocalTime.class),r.getString("review_zone"),r.getString("utc_offset"),r.getObject("review_decision_id",Long.class)));
    public List<Summary> list(Long owner,String status,int limit){
        String filter=switch(status==null?"OPEN":status){case "OPEN"->"q.status NOT IN ('ARCHIVED','RESOLVED')";case "RESOLVED"->"q.status='RESOLVED'";
            case "ARCHIVED"->"q.status='ARCHIVED'";case "RECENT"->"q.status<>'ARCHIVED'";default->throw new PersonalQuestionFailure("INVALID_REQUEST");};
        return jdbc.query(SELECT+" WHERE q.user_id=? AND "+filter+" ORDER BY q.updated_at DESC,q.id DESC LIMIT ?",summary,owner,Math.max(1,Math.min(100,limit)));
    }
    public Optional<Summary> find(Long owner,Long id){return jdbc.query(SELECT+" WHERE q.user_id=? AND q.id=?",summary,owner,id).stream().findFirst();}
    public List<Decision> decisions(Long owner,Long id){return jdbc.query("SELECT * FROM investigation_decisions WHERE user_id=? AND investigation_id=? ORDER BY version DESC",
            (r,n)->new Decision(r.getLong("id"),r.getLong("investigation_id"),r.getString("action_kind"),r.getString("action_text"),r.getString("reason"),r.getObject("decision_date",LocalDate.class),
                    r.getString("time_zone"),r.getLong("version"),r.getObject("supersedes_decision_id",Long.class),r.getTimestamp("created_at").toInstant()),owner,id);}
}

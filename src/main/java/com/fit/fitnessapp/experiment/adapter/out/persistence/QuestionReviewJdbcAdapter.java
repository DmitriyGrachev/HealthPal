package com.fit.fitnessapp.experiment.adapter.out.persistence;
import com.fit.fitnessapp.experiment.application.port.out.QuestionReviewRepositoryPort;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase.Receipt;
import com.fit.fitnessapp.experiment.application.service.QuestionJson;
import com.fit.fitnessapp.experiment.domain.QuestionReview;
import com.fit.fitnessapp.experiment.query.QuestionReviewQuery;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;
@Repository
public class QuestionReviewJdbcAdapter implements QuestionReviewRepositoryPort,QuestionReviewQuery {
    private final JdbcTemplate jdbc;private final Clock clock;
    public QuestionReviewJdbcAdapter(JdbcTemplate jdbc,Clock clock){this.jdbc=jdbc;this.clock=clock;}
    private static Instant instant(ResultSet r,String column)throws SQLException{var value=r.getTimestamp(column);return value==null?null:value.toInstant();}
    private static QuestionReview row(ResultSet r)throws SQLException{
        return new QuestionReview(r.getLong("id"),r.getLong("user_id"),r.getLong("investigation_id"),r.getObject("decision_id",Long.class),
            new QuestionReview.Schedule(r.getObject("local_date",LocalDate.class),r.getObject("local_time",LocalTime.class),r.getString("time_zone"),r.getString("utc_offset"),instant(r,"due_at")),
            r.getString("status"),r.getLong("version"),r.getString("result_note"),instant(r,"created_at"),instant(r,"updated_at"),instant(r,"completed_at"));
    }
    public Optional<QuestionReview> load(Long owner,Long id){return jdbc.query("SELECT * FROM investigation_reviews WHERE user_id=? AND id=?",(r,n)->row(r),owner,id).stream().findFirst();}
    public Optional<QuestionReview> findActive(Long owner,Long question){return jdbc.query("SELECT * FROM investigation_reviews WHERE user_id=? AND investigation_id=? AND status='SCHEDULED'",(r,n)->row(r),owner,question).stream().findFirst();}
    public QuestionReview insert(QuestionReview r){
        var s=r.schedule();
        Long id=jdbc.queryForObject("""
            INSERT INTO investigation_reviews(user_id,investigation_id,decision_id,due_at,local_date,local_time,time_zone,utc_offset,status,version,created_at,updated_at)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id
            """,Long.class,r.owner(),r.questionId(),r.decisionId(),Timestamp.from(s.dueAt()),s.localDate(),s.localTime(),s.timeZone(),s.utcOffset(),r.status(),r.version(),Timestamp.from(r.createdAt()),Timestamp.from(r.updatedAt()));
        return new QuestionReview(id,r.owner(),r.questionId(),r.decisionId(),s,r.status(),r.version(),r.resultNote(),r.createdAt(),r.updatedAt(),r.completedAt());
    }
    public boolean update(QuestionReview r,long expected){
        var s=r.schedule();return jdbc.update("""
            UPDATE investigation_reviews SET due_at=?,local_date=?,local_time=?,time_zone=?,utc_offset=?,status=?,version=?,result_note=?,updated_at=?,completed_at=?
            WHERE user_id=? AND id=? AND version=?
            """,Timestamp.from(s.dueAt()),s.localDate(),s.localTime(),s.timeZone(),s.utcOffset(),r.status(),r.version(),r.resultNote(),Timestamp.from(r.updatedAt()),
                r.completedAt()==null?null:Timestamp.from(r.completedAt()),r.owner(),r.id(),expected)==1;
    }
    public void cancelForQuestion(Long owner,Long question,Instant now){jdbc.update("UPDATE investigation_reviews SET status='CANCELLED',version=version+1,updated_at=? WHERE user_id=? AND investigation_id=? AND status='SCHEDULED'",Timestamp.from(now),owner,question);}
    public Optional<StoredReceipt> receipt(Long owner,UUID command){return jdbc.query("SELECT request_fingerprint,result_metadata::text FROM experiment_command_receipts WHERE user_id=? AND aggregate_type='QUESTION_REVIEW' AND idempotency_key=?",
        (r,n)->new StoredReceipt(r.getString(1),QuestionJson.read(r.getString(2),Receipt.class)),owner,command.toString()).stream().findFirst();}
    public void record(Long owner,String fingerprint,Receipt r){jdbc.update("""
        INSERT INTO experiment_command_receipts(user_id,aggregate_type,aggregate_id,idempotency_key,request_fingerprint,result_version,created_at,result_metadata)
        VALUES(?,'QUESTION_REVIEW',?,?,?,?,?,?::jsonb)
        """,owner,r.questionId(),r.commandId().toString(),fingerprint,r.afterVersion(),Timestamp.from(r.committedAt()),QuestionJson.write(r));}
    private static final String SELECT="SELECT r.*,q.title AS question_title,q.status AS question_status,q.aggregate_version AS question_version FROM investigation_reviews r JOIN investigations q ON q.user_id=r.user_id AND q.id=r.investigation_id ";
    private View view(ResultSet r,int n)throws SQLException{
        var item=row(r);var s=item.schedule();return new View(item.id(),item.questionId(),r.getString("question_title"),r.getString("question_status"),r.getLong("question_version"),item.decisionId(),
            s.dueAt(),s.localDate(),s.localTime(),s.timeZone(),s.utcOffset(),item.status(),item.dueState(clock.instant()),item.version(),item.resultNote(),item.createdAt(),item.updatedAt(),item.completedAt());
    }
    public Optional<View> active(Long owner,Long question){return jdbc.query(SELECT+"WHERE r.user_id=? AND r.investigation_id=? AND r.status='SCHEDULED'",this::view,owner,question).stream().findFirst();}
    public Optional<View> find(Long owner,Long id){return jdbc.query(SELECT+"WHERE r.user_id=? AND r.id=?",this::view,owner,id).stream().findFirst();}
    public List<View> history(Long owner,Long question){return jdbc.query(SELECT+"WHERE r.user_id=? AND r.investigation_id=? ORDER BY r.created_at DESC,r.id DESC",this::view,owner,question);}
    public List<View> scheduled(Long owner,int limit){return jdbc.query(SELECT+"WHERE r.user_id=? AND r.status='SCHEDULED' ORDER BY r.due_at,r.id LIMIT ?",this::view,owner,Math.max(1,Math.min(500,limit)));}
    public Optional<View> next(Long owner,Instant now,boolean due){return jdbc.query(SELECT+"WHERE r.user_id=? AND r.status='SCHEDULED' AND r.due_at "+(due?"<=":">")+" ? ORDER BY r.due_at,r.id LIMIT 1",this::view,owner,Timestamp.from(now)).stream().findFirst();}
    public long scheduledCount(Long owner){return jdbc.queryForObject("SELECT count(*) FROM investigation_reviews WHERE user_id=? AND status='SCHEDULED'",Long.class,owner);}
}

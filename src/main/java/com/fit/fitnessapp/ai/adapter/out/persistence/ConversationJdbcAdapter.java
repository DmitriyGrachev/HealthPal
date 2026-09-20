package com.fit.fitnessapp.ai.adapter.out.persistence;
import com.fit.fitnessapp.ai.application.port.out.ConversationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;

@Repository
public class ConversationJdbcAdapter implements ConversationRepositoryPort {
    private final JdbcTemplate jdbc;
    public ConversationJdbcAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean lockOwner(Long owner,UUID epoch){
        return !jdbc.queryForList("SELECT id FROM users WHERE id=? AND lifecycle_epoch=? FOR UPDATE",Long.class,owner,epoch).isEmpty();
    }
    private final RowMapper<Conversation> conversations=(r,n)->new Conversation(r.getObject("id",UUID.class),r.getString("title"),
            instant(r,"archived_at"),instant(r,"created_at"),instant(r,"updated_at"));
    public Optional<Conversation> conversation(Long owner,UUID id){
        return jdbc.query("SELECT * FROM ai_conversation WHERE user_id=? AND id=?",conversations,owner,id).stream().findFirst();
    }
    public void create(Long owner,UUID epoch,UUID id,Instant now){
        jdbc.update("INSERT INTO ai_conversation(id,user_id,lifecycle_epoch,created_at,updated_at) VALUES(?,?,?,?,?) ON CONFLICT DO NOTHING",id,owner,epoch,ts(now),ts(now));
    }
    public List<Conversation> conversations(Long owner,boolean archived,Instant before,UUID beforeId,int limit){
        if(before==null)return jdbc.query("SELECT * FROM ai_conversation WHERE user_id=? AND (archived_at IS NOT NULL)=? ORDER BY created_at DESC,id DESC LIMIT ?",conversations,owner,archived,limit);
        return jdbc.query("SELECT * FROM ai_conversation WHERE user_id=? AND (archived_at IS NOT NULL)=? AND (created_at,id)<(?,?) ORDER BY created_at DESC,id DESC LIMIT ?",conversations,owner,archived,ts(before),beforeId,limit);
    }
    public void archive(Long owner,UUID id,boolean archived,Instant now){
        jdbc.update("UPDATE ai_conversation SET archived_at=?,updated_at=? WHERE user_id=? AND id=?",archived?ts(now):null,ts(now),owner,id);
    }
    public void delete(Long owner,UUID id){
        var jobs=jdbc.queryForList("SELECT j.id FROM durable_jobs j WHERE j.user_id=? AND j.job_type='CHAT_TURN' AND j.payload_json::jsonb->>'turnId' IN (SELECT id::text FROM ai_chat_turn WHERE user_id=? AND conversation_id=?)",Long.class,owner,owner,id);
        jdbc.update("DELETE FROM knowledge_claim_usage WHERE user_id=? AND consumer_id IN (SELECT 'chat-answer:'||id FROM ai_chat_turn WHERE user_id=? AND conversation_id=?)",owner,owner,id);
        jdbc.update("DELETE FROM ai_conversation WHERE user_id=? AND id=?",owner,id);
        for(Long job:jobs)jdbc.update("DELETE FROM durable_jobs WHERE user_id=? AND id=? AND job_type='CHAT_TURN'",owner,job);
    }
    private static final String TURN_SQL="""
        SELECT t.*,u.content AS user_text,a.answer_json::text AS answer_text
        FROM ai_chat_turn t
        JOIN ai_chat_message u ON u.user_id=t.user_id AND u.turn_id=t.id AND u.role='USER'
        LEFT JOIN ai_chat_message a ON a.user_id=t.user_id AND a.turn_id=t.id AND a.role='ASSISTANT'
        """;
    private final RowMapper<ChatTurn> turns=(r,n)->new ChatTurn(r.getObject("id",UUID.class),r.getObject("conversation_id",UUID.class),
            r.getLong("ordinal"),r.getObject("client_request_id",UUID.class),r.getString("request_fingerprint"),r.getString("status"),
            r.getObject("job_id",Long.class),r.getLong("execution_generation"),new ChatContextScope(r.getString("scope"),
            r.getObject("from_date",LocalDate.class),r.getObject("to_date",LocalDate.class)),r.getString("time_zone"),r.getString("user_text"),
            r.getString("answer_text"),r.getString("context_manifest"),Arrays.asList((UUID[])r.getArray("history_turn_ids").getArray()),
            r.getString("error_code"),instant(r,"created_at"),instant(r,"finished_at"),r.getTimestamp("redacted_at")!=null,r.getBoolean("history_omitted"),
            r.getInt("continuation_version"),r.getString("command_text"),r.getString("pending_prompt"));
    public Optional<ChatTurn> turn(Long owner,UUID id){return jdbc.query(TURN_SQL+" WHERE t.user_id=? AND t.id=?",turns,owner,id).stream().findFirst();}
    public Optional<ChatTurn> byRequest(Long owner,UUID conversation,UUID request){
        return jdbc.query(TURN_SQL+" WHERE t.user_id=? AND t.conversation_id=? AND t.client_request_id=?",turns,owner,conversation,request).stream().findFirst();
    }
    public List<ChatTurn> history(Long owner,UUID conversation,Long before,int limit){
        return jdbc.query(TURN_SQL+" WHERE t.user_id=? AND t.conversation_id=? AND t.ordinal<? ORDER BY t.ordinal DESC LIMIT ?",turns,owner,conversation,before==null?Long.MAX_VALUE:before,limit);
    }
    public Optional<ChatTurn> active(Long owner,UUID conversation){
        return jdbc.query(TURN_SQL+" WHERE t.user_id=? AND t.conversation_id=? AND t.status IN ('QUEUED','RUNNING','WAITING_INPUT')",turns,owner,conversation).stream().findFirst();
    }
    public ChatTurn insert(Long owner,UUID conversation,UUID request,String fingerprint,String text,ChatContextScope scope,String zone,Instant now){
        UUID id=UUID.randomUUID();
        long ordinal=jdbc.queryForObject("SELECT COALESCE(max(ordinal),0)+1 FROM ai_chat_turn WHERE user_id=? AND conversation_id=?",Long.class,owner,conversation);
        jdbc.update("""
            INSERT INTO ai_chat_turn(id,user_id,conversation_id,ordinal,client_request_id,request_fingerprint,status,scope,from_date,to_date,time_zone,created_at)
            VALUES(?,?,?,?,?,?,'QUEUED',?,?,?,?,?)
            """,id,owner,conversation,ordinal,request,fingerprint,scope.scope(),scope.fromDate(),scope.toDate(),zone,ts(now));
        jdbc.update("INSERT INTO ai_chat_message(id,user_id,conversation_id,turn_id,role,content,created_at) VALUES(?,?,?,?,'USER',?,?)",
                UUID.randomUUID(),owner,conversation,id,text,ts(now));
        String title=text.substring(0,text.offsetByCodePoints(0,Math.min(60,text.codePointCount(0,text.length())))).replace('\n',' ');
        jdbc.update("UPDATE ai_conversation SET title=CASE WHEN ?=1 THEN ? ELSE title END,updated_at=? WHERE user_id=? AND id=?",ordinal,title,ts(now),owner,conversation);
        return turn(owner,id).orElseThrow();
    }
    public void linkJob(Long owner,UUID turn,Long job){jdbc.update("UPDATE ai_chat_turn SET job_id=? WHERE user_id=? AND id=?",job,owner,turn);}
    public void cancel(Long owner,UUID turn,Instant now){
        jdbc.update("UPDATE ai_chat_turn SET status='CANCELLED',pending_prompt=NULL,finished_at=? WHERE user_id=? AND id=? AND status IN ('QUEUED','RUNNING','WAITING_INPUT')",ts(now),owner,turn);
        jdbc.update("UPDATE ai_chat_tool_operation SET status='CANCELLED' WHERE user_id=? AND turn_id=? AND status IN ('PROPOSED','APPROVED','WAITING_INPUT')",owner,turn);
    }
    private static Instant instant(ResultSet r,String name)throws SQLException {var t=r.getTimestamp(name);return t==null?null:t.toInstant();}
    private static Timestamp ts(Instant instant){return instant==null?null:Timestamp.from(instant);}
}

package com.fit.fitnessapp.ai.adapter.out.persistence;
import com.fit.fitnessapp.ai.application.port.out.ConversationExecutionPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.Instant;
import java.util.*;
@Repository
public class ConversationExecutionJdbcAdapter implements ConversationExecutionPort {
    private final JdbcTemplate jdbc;
    public ConversationExecutionJdbcAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public void running(Long owner,UUID turn,long generation,String manifest,List<UUID> history,boolean historyOmitted,Instant now){
        jdbc.update(connection->{
            var s=connection.prepareStatement("UPDATE ai_chat_turn SET status='RUNNING',execution_generation=?,context_manifest=?::jsonb,history_turn_ids=?,started_at=?,history_omitted=? WHERE user_id=? AND id=?");
            s.setLong(1,generation);s.setString(2,manifest);s.setArray(3,connection.createArrayOf("uuid",history.toArray()));
            s.setTimestamp(4,Timestamp.from(now));s.setBoolean(5,historyOmitted);s.setLong(6,owner);s.setObject(7,turn);return s;
        });
    }
    public void complete(Long owner,UUID turn,String answer,Instant now){
        jdbc.update("""
            INSERT INTO ai_chat_message(id,user_id,conversation_id,turn_id,role,answer_json,created_at)
            SELECT ?,user_id,conversation_id,id,'ASSISTANT',?::jsonb,? FROM ai_chat_turn WHERE user_id=? AND id=?
            """,UUID.randomUUID(),answer,Timestamp.from(now),owner,turn);
        jdbc.update("UPDATE ai_chat_turn SET status='COMPLETED',error_code=NULL,finished_at=? WHERE user_id=? AND id=?",Timestamp.from(now),owner,turn);
    }
    public void fail(Long owner,UUID turn,String code,Instant now){
        jdbc.update("UPDATE ai_chat_turn SET status='FAILED',error_code=?,finished_at=? WHERE user_id=? AND id=? AND status IN ('QUEUED','RUNNING')",
                code,Timestamp.from(now),owner,turn);
    }
    public void recover(){
        jdbc.update("""
            UPDATE ai_chat_turn t SET status='COMPLETED',error_code='EXPLANATION_UNAVAILABLE',finished_at=NOW()
            FROM durable_jobs j WHERE t.job_id=j.id AND j.job_type='CHAT_TURN' AND j.status IN ('FAILED','SKIPPED')
            AND t.status IN ('QUEUED','RUNNING') AND EXISTS (
                SELECT 1 FROM ai_chat_tool_operation o WHERE o.user_id=t.user_id AND o.turn_id=t.id AND o.status IN ('APPLIED','UNDONE'))
            """);
        jdbc.update("""
            UPDATE ai_chat_turn t SET status='FAILED',error_code='EXECUTION_LOST',finished_at=NOW()
            FROM durable_jobs j WHERE t.job_id=j.id AND j.job_type='CHAT_TURN' AND j.status IN ('FAILED','SKIPPED')
            AND t.status IN ('QUEUED','RUNNING')
            """);
        jdbc.update("""
            UPDATE ai_chat_tool_operation o SET status='FAILED',error_code='EXECUTION_LOST'
            FROM ai_chat_turn t JOIN durable_jobs j ON j.id=t.job_id
            WHERE o.user_id=t.user_id AND o.turn_id=t.id AND o.status IN ('PROPOSED','APPROVED')
            AND t.status IN ('FAILED','COMPLETED') AND j.status IN ('FAILED','SKIPPED')
            """);
        jdbc.update("""
            UPDATE ai_chat_turn t SET status='QUEUED' FROM durable_jobs j
            WHERE t.job_id=j.id AND j.job_type='CHAT_TURN' AND j.status='PENDING' AND t.status='RUNNING'
            """);
    }
    public void forget(Long owner,UUID entry,Instant now){
        var ids=jdbc.queryForList("""
            WITH RECURSIVE affected(id) AS (
                SELECT id FROM ai_chat_turn WHERE user_id=? AND (context_manifest @> ?::jsonb
                    OR id IN (SELECT turn_id FROM ai_chat_tool_operation WHERE user_id=? AND target_entry_id=?))
                UNION
                SELECT t.id FROM ai_chat_turn t JOIN affected a ON a.id=ANY(t.history_turn_ids) WHERE t.user_id=?
            ) SELECT id FROM affected
            """,UUID.class,owner,"{\"sources\":[{\"entryId\":\""+entry+"\"}]}",owner,entry,owner);
        for(var id:ids){
            jdbc.update("DELETE FROM ai_chat_message WHERE user_id=? AND turn_id=? AND role='ASSISTANT'",owner,id);
            jdbc.update("DELETE FROM knowledge_claim_usage WHERE user_id=? AND consumer_id=?",owner,"chat-answer:"+id);
            jdbc.update("""
                UPDATE ai_chat_turn SET redacted_at=?,context_manifest=NULL,history_turn_ids='{}',command_text=NULL,pending_prompt=NULL,
                    status=CASE WHEN status IN ('QUEUED','RUNNING','WAITING_INPUT') THEN 'FAILED' ELSE status END,
                    error_code='SOURCE_FORGOTTEN',finished_at=COALESCE(finished_at,?)
                WHERE user_id=? AND id=?
                """,Timestamp.from(now),Timestamp.from(now),owner,id);
        }
    }
}

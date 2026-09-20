package com.fit.fitnessapp.ai.adapter.out.persistence;

import com.fit.fitnessapp.ai.application.port.out.ChatToolOperationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.Instant;
import java.util.*;

@Repository
public class ChatToolOperationJdbcAdapter implements ChatToolOperationRepositoryPort {
    private final JdbcTemplate jdbc;
    public ChatToolOperationJdbcAdapter(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<String> clarifications(Long owner,UUID turn){return jdbc.queryForList("SELECT user_text FROM ai_chat_continuation WHERE user_id=? AND turn_id=? AND kind='CLARIFY' AND user_text IS NOT NULL ORDER BY after_revision",String.class,owner,turn);}
    private final RowMapper<ChatToolOperation> mapper=(r,n)->new ChatToolOperation(r.getObject("id",UUID.class),r.getObject("conversation_id",UUID.class),
            r.getObject("turn_id",UUID.class),r.getInt("continuation_version"),r.getInt("ordinal"),r.getString("tool_name"),r.getString("status"),
            r.getString("normalized_args")==null?null:ChatJson.read(r.getString("normalized_args"),ChatToolPlan.class),r.getString("outcome"),r.getString("error_code"),
            r.getTimestamp("created_at").toInstant(),r.getTimestamp("committed_at")==null?null:r.getTimestamp("committed_at").toInstant(),r.getObject("undo_of",UUID.class));
    public List<ChatToolOperation> list(Long owner,UUID turn) {
        return jdbc.query("SELECT * FROM ai_chat_tool_operation WHERE user_id=? AND turn_id=? ORDER BY created_at,ordinal,id",mapper,owner,turn);
    }
    public List<ChatToolOperation> recentUndoable(Long owner,UUID conversation) {
        return jdbc.query("SELECT * FROM ai_chat_tool_operation WHERE user_id=? AND conversation_id=? AND status='APPLIED' AND outcome->>'undoEligible'='true' ORDER BY committed_at DESC,id DESC LIMIT 10",mapper,owner,conversation);
    }
    public Optional<ChatToolOperation> find(Long owner,UUID id,boolean lock) {
        return jdbc.query("SELECT * FROM ai_chat_tool_operation WHERE user_id=? AND id=?"+(lock?" FOR UPDATE":""),mapper,owner,id).stream().findFirst();
    }
    public void insert(Long owner,ChatToolOperation op) {
        jdbc.update("""
            INSERT INTO ai_chat_tool_operation(id,user_id,conversation_id,turn_id,continuation_version,ordinal,tool_name,status,normalized_args,target_entry_id,target_goal_id,undo_of,created_at)
            VALUES(?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?)
            """,op.id(),owner,op.conversationId(),op.turnId(),op.revision(),op.ordinal(),op.tool(),op.status(),ChatJson.write(op.plan()),
                op.plan()==null?null:op.plan().targetEntryId(),op.plan()==null?null:op.plan().targetGoalId(),op.undoOf(),Timestamp.from(op.createdAt()));
    }
    public void state(Long owner,UUID id,String status,String error) {
        jdbc.update("UPDATE ai_chat_tool_operation SET status=?,error_code=? WHERE user_id=? AND id=?",status,error,owner,id);
    }
    public void applied(Long owner,UUID id,ChatActionOutcome outcome,Instant now) {
        jdbc.update("UPDATE ai_chat_tool_operation SET status='APPLIED',outcome=?::jsonb,target_entry_id=?,target_goal_id=?,committed_at=?,error_code=NULL WHERE user_id=? AND id=?",
                ChatJson.write(outcome),outcome.entryId(),outcome.goalId(),Timestamp.from(now),owner,id);
    }
    public void waiting(Long owner,UUID turn,String prompt) {
        jdbc.update("UPDATE ai_chat_turn SET status='WAITING_INPUT',pending_prompt=? WHERE user_id=? AND id=?",prompt,owner,turn);
    }
    public Optional<String> continuation(Long owner,UUID turn,UUID request) {
        return jdbc.queryForList("SELECT request_fingerprint FROM ai_chat_continuation WHERE user_id=? AND turn_id=? AND client_request_id=?",String.class,owner,turn,request).stream().findFirst();
    }
    public void continueTurn(Long owner,ChatTurn turn,UUID request,String fingerprint,String kind,String text,Long job,Instant now) {
        int revision=turn.continuationVersion()+1;
        jdbc.update("INSERT INTO ai_chat_continuation(user_id,turn_id,client_request_id,request_fingerprint,before_revision,after_revision,kind,user_text,created_at) VALUES(?,?,?,?,?,?,?,?,?)",
                owner,turn.id(),request,fingerprint,turn.continuationVersion(),revision,kind,text,Timestamp.from(now));
        if(kind.equals("CONFIRM"))jdbc.update("UPDATE ai_chat_tool_operation SET status='APPROVED',continuation_version=? WHERE user_id=? AND turn_id=? AND status='WAITING_INPUT'",revision,owner,turn.id());
        else jdbc.update("UPDATE ai_chat_tool_operation SET status='CANCELLED' WHERE user_id=? AND turn_id=? AND status='WAITING_INPUT'",owner,turn.id());
        String command=kind.equals("CLARIFY")?turn.effectiveCommand()+"\nУточнение: "+text:turn.effectiveCommand();
        jdbc.update("UPDATE ai_chat_turn SET status='QUEUED',continuation_version=?,command_text=?,pending_prompt=NULL,job_id=?,execution_generation=0,error_code=NULL,finished_at=NULL WHERE user_id=? AND id=?",
                revision,command,job,owner,turn.id());
    }
    public void explanationFailed(Long owner,UUID turn,String code,Instant now) {
        jdbc.update("UPDATE ai_chat_turn SET status='COMPLETED',error_code=?,finished_at=? WHERE user_id=? AND id=?",code,Timestamp.from(now),owner,turn);
    }
    public void redact(Long owner,UUID entry) {
        jdbc.update("UPDATE ai_chat_continuation SET user_text=NULL WHERE user_id=? AND turn_id IN (SELECT id FROM ai_chat_turn WHERE user_id=? AND redacted_at IS NOT NULL)",owner,owner);
        jdbc.update("""
            UPDATE ai_chat_tool_operation SET status='REDACTED',normalized_args=NULL,outcome=NULL,error_code='SOURCE_FORGOTTEN'
            WHERE user_id=? AND (target_entry_id=? OR turn_id IN (SELECT id FROM ai_chat_turn WHERE user_id=? AND redacted_at IS NOT NULL))
            """,owner,entry,owner);
    }
}

package com.fit.fitnessapp.ai.adapter.out.persistence;
import com.fit.fitnessapp.api.lifecycle.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.*;
@Component
public class ConversationUserDataLifecycleParticipant implements UserDataLifecycleParticipant {
    private final JdbcTemplate jdbc;
    public ConversationUserDataLifecycleParticipant(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public String key(){return "conversations";}
    public int exportSchemaVersion(){return 2;}
    public UserDataExportFragment exportData(Long owner){
        return new UserDataExportFragment(key(),Map.of(
                "conversations",jdbc.queryForList("SELECT * FROM ai_conversation WHERE user_id=? ORDER BY created_at,id",owner),
                "chatTurns",jdbc.queryForList("SELECT * FROM ai_chat_turn WHERE user_id=? ORDER BY created_at,id",owner),
                "chatMessages",jdbc.queryForList("SELECT * FROM ai_chat_message WHERE user_id=? ORDER BY created_at,id",owner),
                "chatOperations",jdbc.queryForList("SELECT * FROM ai_chat_tool_operation WHERE user_id=? ORDER BY created_at,id",owner),
                "chatContinuations",jdbc.queryForList("SELECT * FROM ai_chat_continuation WHERE user_id=? ORDER BY created_at,client_request_id",owner)));
    }
    public List<DataRetentionDisclosure> retentionDisclosure(){
        return List.of(new DataRetentionDisclosure("conversations",DataRetentionDisclosure.StorageClass.LOCAL_DERIVED,
                DataRetentionDisclosure.RetentionClass.ACCOUNT_LIFETIME,null,List.of(DataRetentionDisclosure.ExternalProcessor.AI_PROVIDER),
                DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED,DataRetentionDisclosure.BackupLimitation.SUBJECT_TO_BACKUP_RETENTION));
    }
    public void deleteData(Long owner){
        jdbc.update("DELETE FROM knowledge_claim_usage WHERE user_id=? AND consumer_id LIKE 'chat-answer:%'",owner);
        jdbc.update("DELETE FROM ai_conversation WHERE user_id=?",owner);
        jdbc.update("DELETE FROM durable_jobs WHERE user_id=? AND job_type='CHAT_TURN'",owner);
    }
}

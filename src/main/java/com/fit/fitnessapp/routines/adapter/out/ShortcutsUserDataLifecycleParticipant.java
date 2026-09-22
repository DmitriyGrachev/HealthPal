package com.fit.fitnessapp.routines.adapter.out;
import com.fit.fitnessapp.api.lifecycle.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.*;
@Component
public class ShortcutsUserDataLifecycleParticipant implements UserDataLifecycleParticipant {
    private final JdbcTemplate jdbc;
    public ShortcutsUserDataLifecycleParticipant(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public String key(){return "routines";}
    public UserDataExportFragment exportData(Long owner){return new UserDataExportFragment(key(),Map.of(
        "journalTemplates",jdbc.queryForList("SELECT id,version,payload::text AS payload,updated_at FROM journal_template WHERE user_id=? ORDER BY id",owner),
        "journalFavorites",jdbc.queryForList("SELECT food_id,created_at FROM journal_favorite_food WHERE user_id=? ORDER BY food_id",owner),
        "journalShortcutCommands",jdbc.queryForList("SELECT command_id,receipt::text AS receipt,created_at FROM journal_shortcut_command WHERE user_id=? ORDER BY command_id",owner)));}
    public void deleteData(Long owner){jdbc.update("DELETE FROM journal_shortcut_command WHERE user_id=?",owner);jdbc.update("DELETE FROM journal_favorite_food WHERE user_id=?",owner);jdbc.update("DELETE FROM journal_template WHERE user_id=?",owner);}
    public List<DataRetentionDisclosure> retentionDisclosure(){return List.of(new DataRetentionDisclosure("journal_shortcuts",DataRetentionDisclosure.StorageClass.LOCAL_CANONICAL,DataRetentionDisclosure.RetentionClass.ACCOUNT_LIFETIME,null,List.of(),DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED,DataRetentionDisclosure.BackupLimitation.SUBJECT_TO_BACKUP_RETENTION));}
}

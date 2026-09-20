package com.fit.fitnessapp.knowledge.adapter.out.persistence;

import com.fit.fitnessapp.api.lifecycle.DataRetentionDisclosure;
import com.fit.fitnessapp.api.lifecycle.UserDataExportFragment;
import com.fit.fitnessapp.api.lifecycle.UserDataLifecycleParticipant;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class KnowledgeUserDataLifecycleParticipant implements UserDataLifecycleParticipant {
    private final JdbcTemplate jdbc;

    @Override
    public String key() {
        return "knowledge";
    }

    @Override
    public int exportSchemaVersion() {
        return 6;
    }

    @Override
    public UserDataExportFragment exportData(Long userId) {
        var data = new java.util.LinkedHashMap<String, Object>(Map.of(
                "knowledgeClaims", jdbc.queryForList("""
                        SELECT id, subject, subject_normalized, predicate, predicate_normalized,
                               value::text AS value, value_type, unit, origin, verification,
                               temporal_status, confidence_basis, confidence_score, source_type,
                               source_id, source_version, observed_at, valid_from, valid_until,
                               content_hash, schema_version, supersedes_claim_id, aggregate_version,
                               created_at, updated_at, personal_entry_id, personal_segment_id,
                               personal_from_date, personal_until_date, personal_time_zone,
                               personal_until_time_zone, personal_origin, personal_note_id
                          FROM knowledge_claims WHERE user_id = ? ORDER BY id
                        """, userId),
                "claimEvidence", jdbc.queryForList("""
                        SELECT id, claim_id, evidence_type, evidence_id, evidence_version,
                               content_hash, observed_at, created_at
                          FROM knowledge_claim_evidence WHERE user_id = ? ORDER BY id
                        """, userId),
                "commandReceipts", jdbc.queryForList("""
                        SELECT id, idempotency_key, outcome, result_claim_id, result_version,
                               source_type, source_id, source_version, created_at
                          FROM knowledge_claim_command_receipts WHERE user_id = ? ORDER BY id
                        """, userId),
                "claimUsage", jdbc.queryForList("""
                        SELECT id, claim_id, claim_version, claim_content_hash, purpose, consumer_id, used_at
                          FROM knowledge_claim_usage WHERE user_id = ? ORDER BY id
                        """, userId),
                "claimConflicts", jdbc.queryForList("""
                        SELECT id, left_claim_id, right_claim_id, reason, status, created_at,
                               aggregate_version, left_version, right_version, updated_at
                          FROM knowledge_claim_conflicts WHERE user_id = ? ORDER BY id
                        """, userId),
                "conflictCommandReceipts", jdbc.queryForList("""
                        SELECT conflict_id, expected_version, action, result_version, created_at
                          FROM knowledge_conflict_command_receipts WHERE user_id = ? ORDER BY created_at, conflict_id
                        """, userId),
                "claimDrift", jdbc.queryForList("""
                        SELECT claim_id, reason, claim_version, detected_at
                          FROM knowledge_claim_drift WHERE user_id = ? ORDER BY claim_id, reason
                        """, userId),
                "projectionGenerations", jdbc.queryForList("""
                        SELECT id, projection_kind, status, schema_version, base_generation_id,
                               failure_code, created_at, activated_at, finished_at
                          FROM memory_projection_generations WHERE user_id = ? ORDER BY created_at, id
                        """, userId),
                "deletionReceipts", jdbc.queryForList("""
                        SELECT id, deleted_claim_id, deleted_at, schema_version
                          FROM knowledge_deletion_receipts WHERE owner_id = ? ORDER BY id
                        """, userId)));
        data.put("personalEntries", jdbc.queryForList("SELECT * FROM knowledge_personal_entries WHERE user_id=? ORDER BY id", userId));
        data.put("personalOperations", jdbc.queryForList("SELECT * FROM knowledge_personal_entry_operations WHERE user_id=? ORDER BY committed_at,command_id", userId));
        data.put("personalDeletions", jdbc.queryForList("SELECT * FROM knowledge_personal_deletions WHERE user_id=? ORDER BY deleted_at,command_id", userId));
        return new UserDataExportFragment(key(), data);
    }

    @Override
    public List<DataRetentionDisclosure> retentionDisclosure() {
        return List.of(
                disclosure("knowledge_personal_entries", DataRetentionDisclosure.StorageClass.LOCAL_CANONICAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure("knowledge_personal_entry_operations", DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL),
                disclosure("knowledge_personal_deletions", DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL),
                disclosure(
                        "knowledge_claims",
                        DataRetentionDisclosure.StorageClass.LOCAL_CANONICAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure(
                        "knowledge_claim_evidence",
                        DataRetentionDisclosure.StorageClass.LOCAL_CANONICAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure(
                        "knowledge_claim_command_receipts",
                        DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL),
                disclosure(
                        "knowledge_claim_usage",
                        DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL),
                disclosure(
                        "knowledge_claim_conflicts",
                        DataRetentionDisclosure.StorageClass.LOCAL_DERIVED,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure(
                        "knowledge_conflict_command_receipts",
                        DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL),
                disclosure(
                        "knowledge_claim_drift",
                        DataRetentionDisclosure.StorageClass.LOCAL_DERIVED,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure(
                        "memory_projection_generations",
                        DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED),
                disclosure(
                        "knowledge_deletion_receipts",
                        DataRetentionDisclosure.StorageClass.LOCAL_OPERATIONAL,
                        DataRetentionDisclosure.DeletionScope.LOCAL_OPERATIONAL));
    }

    @Override
    public void deleteData(Long userId) {
        jdbc.update("DELETE FROM knowledge_personal_entry_operations WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_personal_deletions WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_conflict_command_receipts WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claim_drift WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM memory_projection_generations WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claim_command_receipts WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claim_usage WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claim_conflicts WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claim_evidence WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_claims WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_personal_entries WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM knowledge_deletion_receipts WHERE owner_id = ?", userId);
    }

    private DataRetentionDisclosure disclosure(
            String category,
            DataRetentionDisclosure.StorageClass storageClass,
            DataRetentionDisclosure.DeletionScope deletionScope) {
        return new DataRetentionDisclosure(
                category,
                storageClass,
                DataRetentionDisclosure.RetentionClass.ACCOUNT_LIFETIME,
                null,
                List.of(),
                deletionScope,
                DataRetentionDisclosure.BackupLimitation.SUBJECT_TO_BACKUP_RETENTION);
    }
}

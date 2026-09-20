package com.fit.fitnessapp.memory.adapter.out.persistence;

import com.fit.fitnessapp.exception.FeatureDisabledException;
import com.fit.fitnessapp.knowledge.context.UserContextRequest;
import com.fit.fitnessapp.knowledge.spi.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.memory.embeddings-enabled", havingValue = "false")
public class DisabledKnowledgeProjectionAdapter implements MemoryProjectionPort, ContextNarrativeSearch {
    private final JdbcTemplate jdbc;
    public DisabledKnowledgeProjectionAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public void index(UUID generation, ClaimProjection projection) { throw new FeatureDisabledException("EMBEDDINGS"); }
    @Override public Matches search(UserContextRequest request) { return new Matches(false, List.of()); }
    @Override public boolean contains(Long userId, UUID generation, ClaimProjection.SourceRef source) {
        return sources(userId, generation).contains(source);
    }
    @Override public List<ClaimProjection.SourceRef> sources(Long userId, UUID generation) {
        return jdbc.query("""
                SELECT projection_claim_id, projection_source_type, projection_source_id, projection_source_version,
                       projection_aggregate_version, projection_content_hash, projection_schema_version
                  FROM user_memory WHERE user_id = ? AND projection_generation_id = ? ORDER BY projection_claim_id
                """, (rs, row) -> new ClaimProjection.SourceRef(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getLong(4), rs.getLong(5), rs.getString(6), rs.getInt(7)), userId, generation);
    }
    @Override public void deleteGeneration(Long userId, UUID generation) {
        jdbc.update("DELETE FROM user_memory WHERE user_id = ? AND projection_generation_id = ?", userId, generation);
    }
    @Override public void deleteClaim(Long userId, Long claimId) {
        jdbc.update("DELETE FROM user_memory WHERE user_id = ? AND projection_claim_id = ?", userId, claimId);
    }
}

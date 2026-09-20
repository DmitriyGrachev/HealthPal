package com.fit.fitnessapp.memory.application.service;

import com.fit.fitnessapp.exception.FeatureDisabledException;
import com.fit.fitnessapp.memory.application.port.in.MemoryQueryUseCase;
import com.fit.fitnessapp.memory.domain.UserMemory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@ConditionalOnProperty(name = "app.memory.embeddings-enabled", havingValue = "false")
public class DisabledMemoryQueryService implements MemoryQueryUseCase {
    public List<UserMemory> findRelevantMemories(Long userId, String query, int limit) { throw new FeatureDisabledException("EMBEDDINGS"); }
    public List<UserMemory> findLongTermFacts(Long userId, int limit) { throw new FeatureDisabledException("EMBEDDINGS"); }
    public List<UserMemory> findRecentContext(Long userId, int days, int limit) { throw new FeatureDisabledException("EMBEDDINGS"); }
}

package com.fit.fitnessapp.knowledge.api;

import java.time.Instant;
import java.util.UUID;

public record PersonalContextChangedEvent(Long userId, UUID entryId, UUID operationId, String action,
        long beforeVersion, long afterVersion, Instant affectedFrom, Instant affectedUntil, Instant occurredAt) {}

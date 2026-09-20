package com.fit.fitnessapp.knowledge.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PersonalContextEntry(UUID id, Long userId, String key, long version,
        Instant createdAt, Instant updatedAt, List<PersonalEntrySegment> segments) {
    public PersonalContextEntry { segments = List.copyOf(segments); }
}

package com.fit.fitnessapp.knowledge.context;
import java.time.*;
import java.util.UUID;
public record PersonalFactView(UUID entryId,long entryVersion,String key,String label,String kind,UUID segmentId,
        Long claimId,long sourceVersion,String value,LocalDate fromDate,LocalDate untilDateExclusive,String timeZone,
        String untilTimeZone,Instant validFrom,Instant validUntil,Instant recordedAt,String origin,Long originNoteId,
        String sourceType,String sourceId) {}

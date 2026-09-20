package com.fit.fitnessapp.knowledge.domain;

import java.time.*;
import java.util.UUID;

public record PersonalEntrySegment(UUID id, Long claimId, long sourceVersion, String value,
        LocalDate fromDate, LocalDate untilDateExclusive, String timeZone, String origin,
        Long originNoteId, Instant recordedAt, String untilTimeZone) {
    public PersonalEntrySegment(UUID id, Long claimId, long sourceVersion, String value,
            LocalDate fromDate, LocalDate untilDateExclusive, String timeZone, String origin,
            Long originNoteId, Instant recordedAt) {
        this(id, claimId, sourceVersion, value, fromDate, untilDateExclusive, timeZone, origin,
                originNoteId, recordedAt, timeZone);
    }
    public PersonalEntrySegment {
        if (id == null || fromDate == null || timeZone == null || recordedAt == null
                || untilTimeZone == null)
            throw new PersonalContextException("INVALID_PERIOD");
        try {
            if (!ZoneId.getAvailableZoneIds().contains(timeZone) && !timeZone.equals("UTC"))
                throw new DateTimeException("Unknown zone");
            ZoneId.of(timeZone);
            ZoneId.of(untilTimeZone);
        } catch (DateTimeException e) { throw new PersonalContextException("INVALID_TIME_ZONE"); }
        if (value == null || value.isBlank()) throw new PersonalContextException("INVALID_VALUE");
        value = value.trim().replaceAll("\\s+", " ");
        if (value.length() > 2000) throw new PersonalContextException("INVALID_VALUE");
        if (!"MANUAL".equals(origin) && !"LEGACY_NOTE".equals(origin))
            throw new PersonalContextException("INVALID_SOURCE");
        if (untilDateExclusive != null && !untilDateExclusive.atStartOfDay(ZoneId.of(untilTimeZone)).toInstant()
                .isAfter(fromDate.atStartOfDay(ZoneId.of(timeZone)).toInstant()))
            throw new PersonalContextException("INVALID_PERIOD");
    }
    public Instant validFrom() { return fromDate.atStartOfDay(ZoneId.of(timeZone)).toInstant(); }
    public Instant validUntil() { return untilDateExclusive == null ? null : untilDateExclusive.atStartOfDay(ZoneId.of(untilTimeZone)).toInstant(); }
    public boolean appliesAt(Instant at) { return !validFrom().isAfter(at) && (validUntil() == null || at.isBefore(validUntil())); }
    public boolean overlaps(Instant from, Instant until) {
        return (until == null || validFrom().isBefore(until)) && (validUntil() == null || from.isBefore(validUntil()));
    }
    public PersonalEntrySegment edit(String text, LocalDate from, LocalDate until, String zone) {
        return new PersonalEntrySegment(id, claimId, sourceVersion, text, from, until, zone, origin, originNoteId, recordedAt);
    }
    public PersonalEntrySegment ending(LocalDate until, String zone) {
        return new PersonalEntrySegment(id, claimId, sourceVersion, value, fromDate, until, timeZone,
                origin, originNoteId, recordedAt, zone);
    }
}

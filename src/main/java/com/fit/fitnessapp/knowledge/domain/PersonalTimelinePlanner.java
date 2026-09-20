package com.fit.fitnessapp.knowledge.domain;

import java.time.*;
import java.util.*;

public final class PersonalTimelinePlanner {
    private PersonalTimelinePlanner() {}
    public static List<PersonalEntrySegment> split(List<PersonalEntrySegment> segments, UUID id,
            LocalDate from, String value, String zone, UUID newId) {
        var previous = selected(segments, id);
        var boundary = boundary(from, zone);
        if (boundary.isBefore(previous.validFrom())
                || previous.validUntil() != null && !boundary.isBefore(previous.validUntil()))
            throw new PersonalContextException("INVALID_PERIOD");
        var result = new ArrayList<>(segments);
        result.remove(previous);
        if (boundary.equals(previous.validFrom())) {
            result.add(new PersonalEntrySegment(id, previous.claimId(), previous.sourceVersion(), value,
                    previous.fromDate(), previous.untilDateExclusive(), previous.timeZone(), "MANUAL", null,
                    previous.recordedAt(), previous.untilTimeZone()));
        } else {
            result.add(previous.ending(from, zone));
            result.add(new PersonalEntrySegment(newId, null, 0, value, from, previous.untilDateExclusive(),
                    zone, "MANUAL", null, previous.recordedAt(), previous.untilTimeZone()));
        }
        return validate(result);
    }
    public static List<PersonalEntrySegment> correct(List<PersonalEntrySegment> segments, UUID id,
            String value, LocalDate from, LocalDate until, String zone) {
        var previous = selected(segments, id);
        var result = new ArrayList<>(segments);
        result.remove(previous);
        result.add(previous.edit(value, from, until, zone));
        return validate(result);
    }
    public static List<PersonalEntrySegment> retire(List<PersonalEntrySegment> segments, LocalDate from, String zone) {
        var boundary = boundary(from, zone);
        var result = new ArrayList<PersonalEntrySegment>();
        for (var segment : segments) {
            if (!segment.validFrom().isBefore(boundary)) continue;
            result.add(segment.validUntil() == null || segment.validUntil().isAfter(boundary)
                    ? segment.ending(from, zone) : segment);
        }
        return validate(result);
    }
    public static List<PersonalEntrySegment> append(List<PersonalEntrySegment> segments, PersonalEntrySegment added) {
        var result = new ArrayList<>(segments); result.add(added); return validate(result);
    }
    public static List<PersonalEntrySegment> validate(List<PersonalEntrySegment> segments) {
        var sorted = segments.stream().sorted(Comparator.comparing(PersonalEntrySegment::validFrom)).toList();
        var ids = new HashSet<UUID>();
        for (int i = 0; i < sorted.size(); i++) {
            if (!ids.add(sorted.get(i).id())) throw new PersonalContextException("PERIOD_OVERLAP");
            if (i > 0 && (sorted.get(i - 1).validUntil() == null
                    || sorted.get(i).validFrom().isBefore(sorted.get(i - 1).validUntil())))
                throw new PersonalContextException("PERIOD_OVERLAP");
        }
        return sorted;
    }
    private static PersonalEntrySegment selected(List<PersonalEntrySegment> segments, UUID id) {
        return segments.stream().filter(s -> s.id().equals(id)).findFirst()
                .orElseThrow(() -> new PersonalContextException("SEGMENT_NOT_FOUND"));
    }
    public static Instant boundary(LocalDate date, String zone) {
        if (date == null || zone == null) throw new PersonalContextException("INVALID_PERIOD");
        try { return date.atStartOfDay(ZoneId.of(zone)).toInstant(); }
        catch (DateTimeException e) { throw new PersonalContextException("INVALID_TIME_ZONE"); }
    }
}

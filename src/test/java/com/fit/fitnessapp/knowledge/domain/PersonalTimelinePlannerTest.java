package com.fit.fitnessapp.knowledge.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class PersonalTimelinePlannerTest {
    private final UUID oldId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID newId = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private PersonalEntrySegment original() {
        return new PersonalEntrySegment(oldId, 1L, 1, "Вечером", LocalDate.parse("2026-09-01"),
                null, "Europe/Chisinau", "MANUAL", null, Instant.parse("2026-09-08T09:00:00Z"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"future", "correction", "retire", "overlap", "dst", "timezone"})
    void preservesTheMeaningOfPeriods(String scenario) {
        var split = PersonalTimelinePlanner.split(List.of(original()), oldId, LocalDate.parse("2026-09-14"),
                "Утром", "Europe/Chisinau", newId);
        switch (scenario) {
            case "future" -> {
                assertThat(split).filteredOn(s -> s.appliesAt(Instant.parse("2026-09-13T20:59:59Z")))
                        .extracting(PersonalEntrySegment::value).containsExactly("Вечером");
                assertThat(split).filteredOn(s -> s.appliesAt(Instant.parse("2026-09-13T21:00:00Z")))
                        .extracting(PersonalEntrySegment::value).containsExactly("Утром");
            }
            case "correction" -> {
                var corrected = PersonalTimelinePlanner.correct(split, oldId, "Днём",
                        LocalDate.parse("2026-09-01"), LocalDate.parse("2026-09-14"), "Europe/Chisinau");
                assertThat(corrected).filteredOn(s -> s.appliesAt(Instant.parse("2026-09-03T12:00:00Z")))
                        .extracting(PersonalEntrySegment::value).containsExactly("Днём");
                assertThat(corrected).extracting(PersonalEntrySegment::value).containsExactly("Днём", "Утром");
            }
            case "retire" -> {
                var ended = PersonalTimelinePlanner.retire(split, LocalDate.parse("2026-09-10"), "Europe/Chisinau");
                assertThat(ended).hasSize(1);
                assertThat(ended.getFirst().untilDateExclusive()).isEqualTo(LocalDate.parse("2026-09-10"));
                assertThat(ended).noneMatch(s -> s.appliesAt(Instant.parse("2026-09-20T12:00:00Z")));
            }
            case "overlap" -> assertThatThrownBy(() -> PersonalTimelinePlanner.correct(split, oldId, "Днём",
                    LocalDate.parse("2026-09-01"), LocalDate.parse("2026-09-15"), "Europe/Chisinau"))
                    .isInstanceOf(PersonalContextException.class).hasMessageContaining("PERIOD_OVERLAP");
            case "dst" -> {
                var day = new PersonalEntrySegment(newId, null, 0, "Событие", LocalDate.parse("2026-03-29"),
                        LocalDate.parse("2026-03-30"), "Europe/Chisinau", "MANUAL", null, Instant.now());
                assertThat(day.validFrom()).isEqualTo(Instant.parse("2026-03-28T22:00:00Z"));
                assertThat(day.validUntil()).isEqualTo(Instant.parse("2026-03-29T21:00:00Z"));
            }
            case "timezone" -> {
                var moved = PersonalTimelinePlanner.split(List.of(original()),oldId,LocalDate.parse("2026-09-14"),
                        "Утром","America/New_York",newId);
                assertThat(moved.getFirst().validFrom()).isEqualTo(original().validFrom());
                assertThat(moved.getFirst().validUntil()).isEqualTo(Instant.parse("2026-09-14T04:00:00Z"));
                assertThat(moved.getLast().validFrom()).isEqualTo(moved.getFirst().validUntil());
            }
            default -> throw new AssertionError(scenario);
        }
    }
}

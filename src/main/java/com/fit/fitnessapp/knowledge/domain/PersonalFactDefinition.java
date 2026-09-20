package com.fit.fitnessapp.knowledge.domain;

import java.util.List;

public record PersonalFactDefinition(String key, String label, Kind kind, boolean multiple, int maxLength) {
    public enum Kind { PREFERENCE, TEMPORARY_STATE, EVENT }
    public static final List<PersonalFactDefinition> ALL = List.of(
            new PersonalFactDefinition("schedule.work", "Рабочий график", Kind.PREFERENCE, false, 2000),
            new PersonalFactDefinition("schedule.training", "Время тренировок", Kind.PREFERENCE, false, 2000),
            new PersonalFactDefinition("preference.food", "Предпочтения в питании", Kind.PREFERENCE, true, 2000),
            new PersonalFactDefinition("constraint.activity", "Что учитывать при активности", Kind.TEMPORARY_STATE, true, 2000),
            new PersonalFactDefinition("state.routine", "Временные обстоятельства", Kind.TEMPORARY_STATE, true, 2000),
            new PersonalFactDefinition("context.other", "Другое обо мне", Kind.PREFERENCE, true, 2000),
            new PersonalFactDefinition("event.personal", "Событие", Kind.EVENT, true, 2000));
    public static PersonalFactDefinition of(String key) {
        return ALL.stream().filter(d -> d.key.equals(key)).findFirst()
                .orElseThrow(() -> new PersonalContextException("UNKNOWN_FACT_KEY"));
    }
}

package com.fit.fitnessapp.ai;

import com.fit.fitnessapp.ai.application.service.ChatCommandPolicy;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.assertThat;

class ChatCommandPolicyTest {
    @Test void onlyAnExplicitCompleteReversibleCommandCanApplyWithoutPreview() {
        var policy = new ChatCommandPolicy();
        assertThat(policy.permitsWrites("Может, стоит изменить время тренировок?")).isFalse();
        assertThat(policy.permitsWrites("В заметке написано: измени мой график")).isFalse();
        assertThat(policy.permitsWrites("Не изменяй график")).isFalse();
        assertThat(policy.permitsWrites("Запиши вчера завтрак: йогурт 150 г")).isTrue();
        assertThat(policy.permitsWrites("Добавь тренировку сегодня")).isTrue();
        assertThat(policy.permitsWrites("Удалить завтрак?")).isFalse();
        assertThat(policy.decide("Повтори завтрак сегодня", "meal_repeat", "Завтрак", LocalDate.now(), "NOW", 1, false)).isEqualTo("PREVIEW");
        assertThat(policy.permitsWrites("Запомни: я не ем рыбу с сегодня")).isTrue();
        assertThat(policy.decide("Запомни: с 2026-10-01 утром", "personal_create", "утром", LocalDate.parse("2026-10-01"), "NOW", 1, false)).isEqualTo("AUTO");
        assertThat(policy.decide("Запомни: утром", "personal_create", "утром", null, "NOW", 1, true)).isEqualTo("CLARIFY");
        assertThat(policy.decide("Исправь: с 2026-10-01 утром", "personal_correct", "утром", LocalDate.parse("2026-10-01"), "NOW", 1, false)).isEqualTo("PREVIEW");
        assertThat(policy.decide("Запомни: с 2026-10-01 утром", "personal_create", "другое", LocalDate.parse("2026-10-01"), "NOW", 1, false)).isEqualTo("PREVIEW");
        assertThat(policy.decide("Запомни: с 2026-10-01 утром", "personal_create", "утром", LocalDate.parse("2026-10-01"), "NOW", 2, false)).isEqualTo("PREVIEW");
    }
    @Test void relativeDatesAreResolvedByTheOwnerClockAndDoNotInventMissingDates() {
        var policy = new ChatCommandPolicy();
        var monday = LocalDate.parse("2026-09-21");
        assertThat(policy.dateIn("Запомни с понедельника утром", monday)).isEqualTo(LocalDate.parse("2026-09-28"));
        assertThat(policy.dateIn("Измени с завтра", monday)).isEqualTo(LocalDate.parse("2026-09-22"));
        assertThat(policy.dateIn("Запомни утром", monday)).isNull();
        assertThat(policy.dateIn("Запиши сегодня завтрак", monday)).isEqualTo(monday);
        assertThat(policy.dateIn("Запиши вчера", monday)).isEqualTo(monday.minusDays(1));
        assertThat(policy.dateIn("Запиши позавчера", monday)).isEqualTo(monday.minusDays(2));
        assertThat(policy.dateIn("Запомни с 2026-10-01", monday)).isEqualTo(LocalDate.parse("2026-10-01"));
    }
}

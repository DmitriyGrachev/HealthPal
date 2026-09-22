package com.fit.fitnessapp.nutrition.adapter.out.api;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.*;
class FatSecretLiveJsonTest {
    @Test void liveDiaryKeepsDecimalsUnknownsAndRequestedDateWithoutInferringPortionMass() {
        var date = LocalDate.of(2026,9,18);
        String body = """
                {"food_entries":{"food_entry":[{"food_entry_id":"42","date_int":"%s","food_entry_name":"private-marker",
                "food_entry_description":"2 cups","meal":"Breakfast","number_of_units":"2","calories":"97.5","fat":"0"}]}}
                """.formatted(date.toEpochDay());
        var entries = FatSecretLiveJson.day(body, date);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().macros().kcal()).isEqualByComparingTo("97.5");
        assertThat(entries.getFirst().macros().proteinG()).isNull();
        assertThat(entries.getFirst().macros().fatG()).isZero();
        assertThat(entries.getFirst().description()).isEqualTo("2 cups");
        assertThat(entries.toString()).doesNotContain("private-marker");
        assertThatThrownBy(() -> FatSecretLiveJson.day(body, date.plusDays(1))).hasMessage("FATSECRET_RESPONSE_INVALID");
        assertThatThrownBy(() -> FatSecretLiveJson.day("{\"error\":{\"code\":\"9\",\"message\":\"private-marker\"}}", date)).hasMessage("FATSECRET_AUTH_REQUIRED").hasNoCause();
        assertThatThrownBy(() -> FatSecretLiveJson.day("{}", date)).hasMessage("FATSECRET_RESPONSE_INVALID");
        assertThat(FatSecretLiveJson.day("{\"food_entries\":{\"food_entry\":[]}}", date)).isEmpty();
    }
    @Test void monthHonorsRequestedMonthAndDoesNotCreateMissingDays() {
        var month = YearMonth.of(2026,9);
        String body = "{\"month\":{\"day\":[{\"date_int\":\"" + month.atDay(3).toEpochDay() + "\",\"calories\":\"120.25\"}]}}";
        var days = FatSecretLiveJson.month(body, month);
        assertThat(days).hasSize(1);
        assertThat(days.getFirst().date()).isEqualTo(month.atDay(3));
        assertThat(days.getFirst().macros().kcal()).isEqualByComparingTo("120.25");
        assertThat(days.getFirst().macros().proteinG()).isNull();
        assertThatThrownBy(() -> FatSecretLiveJson.month(body, month.minusMonths(1))).hasMessage("FATSECRET_RESPONSE_INVALID");
    }
}

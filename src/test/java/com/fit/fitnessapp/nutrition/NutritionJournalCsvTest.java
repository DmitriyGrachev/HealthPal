package com.fit.fitnessapp.nutrition;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalCsv;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class NutritionJournalCsvTest {
    @Test void parsesQuotedNamesAndUnknownNumbersButRejectsProvidersAndIncompleteRows() {
        String csv = NutritionJournalCsv.HEADER + "\n2026-09-18,USER_FILE,,Завтрак,\"Йогурт, без сахара\",150,G,100,G,,,65,,,,LABEL,\"одна\nзаметка\"\n";
        var parsed = NutritionJournalCsv.parse(csv);
        assertThat(parsed.errors()).isEmpty();
        assertThat(parsed.rows()).singleElement().satisfies(r -> {
            assertThat(r.draft().lines().getFirst().food().name()).isEqualTo("Йогурт, без сахара");
            assertThat(r.totals().kcal()).isEqualByComparingTo("97.5");
            assertThat(r.totals().proteinG()).isNull();
        });
        assertThat(NutritionJournalCsv.parse(csv.replace("USER_FILE", "FATSECRET")).errors()).isNotEmpty();
        assertThat(NutritionJournalCsv.parse(NutritionJournalCsv.HEADER + "\n2026-09-18,USER_FILE").errors()).isNotEmpty();
        assertThat(NutritionJournalCsv.parse(csv.substring(0, csv.length() - 2)).errors()).isNotEmpty();
    }
}

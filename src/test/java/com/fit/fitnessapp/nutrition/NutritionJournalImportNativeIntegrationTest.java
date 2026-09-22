package com.fit.fitnessapp.nutrition;
import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalCsv;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static com.fit.fitnessapp.nutrition.NutritionJournalNativeIntegrationTest.*;

class NutritionJournalImportNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired ApplicationContext app;
    @Autowired JdbcTemplate jdbc;
    @Test void importsAreAtomicRepeatableAndReplacementNeverTouchesManualMeals() {
        var importer = app.getBeanProvider(NutritionImport.class).getIfAvailable();
        assertThat(importer).as("Personal CSV import is available").isNotNull();
        var journal = app.getBean(NutritionJournal.class);
        String name = "import-" + UUID.randomUUID().toString().substring(0, 8);
        long owner = jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,?) RETURNING id", Long.class, name, name + "@example.invalid", "unused");
        try {
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, owner);
            LocalDate date = LocalDate.of(2026, 9, 18);
            var own = journal.execute(owner, epoch, new NutritionJournal.Command(UUID.randomUUID(), NutritionJournal.Action.CREATE_MEAL, null, null, meal(date, spec("65"), "150"), null, null, null, null));
            String row = "2026-09-18,USER_FILE,,Перекус,Яблоко,100,G,100,G,,,52,,,,LABEL,\n";
            String csv = NutritionJournalCsv.HEADER + "\n" + row + row;
            var preview = importer.preview(owner, csv);
            assertThat(preview.errors()).isEmpty(); assertThat(preview.rows()).hasSize(2);
            var request = new NutritionImport.Confirmation(UUID.randomUUID(), csv, preview.stateHash(), null, null);
            var receipt = importer.confirm(owner, epoch, request);
            assertThat(importer.confirm(owner, epoch, request)).isEqualTo(receipt);
            importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), csv, importer.preview(owner, csv).stateHash(), null, null));
            assertThat(journal.day(owner, date).meals()).hasSize(3);
            String changed = csv.replace("100,G,100,G", "200,G,100,G");
            var replacement = importer.preview(owner, changed);
            assertThat(replacement.needsDecision()).isTrue();
            assertThatThrownBy(() -> importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), changed, replacement.stateHash(), null, null))).hasMessageContaining("IMPORT_MODE_REQUIRED");
            importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), changed, replacement.stateHash(), NutritionImport.Mode.REPLACE, receipt.targetId()));
            assertThat(journal.day(owner, date).meals()).hasSize(3);
            assertThat(journal.meal(owner, own.targetId()).lineTotals().getFirst().kcal()).isEqualByComparingTo("97.5");
            String withId = NutritionJournalCsv.HEADER + "\n" + row.replace("USER_FILE,,", "USER_FILE,entry-1,");
            var identified = importer.preview(owner, withId);
            String concurrent = changed + "\n";
            var beforeOtherImport = importer.preview(owner, concurrent);
            importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), withId, identified.stateHash(), NutritionImport.Mode.ADD, null));
            assertThatThrownBy(() -> importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), concurrent, beforeOtherImport.stateHash(), NutritionImport.Mode.ADD, null))).hasMessageContaining("IMPORT_PREVIEW_CHANGED");
            String updated = withId.replace(",52,", ",53,");
            importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), updated, importer.preview(owner, updated).stateHash(), NutritionImport.Mode.ADD, null));
            assertThat(journal.day(owner, date).meals()).hasSize(4);
            assertThat(journal.day(owner, date).meals()).filteredOn(m -> "entry-1".equals(m.externalId())).singleElement().satisfies(m -> assertThat(m.version()).isEqualTo(2));
            String bad = csv + "broken,row\n";
            assertThat(importer.preview(owner, bad).errors()).isNotEmpty();
            assertThatThrownBy(() -> importer.confirm(owner, epoch, new NutritionImport.Confirmation(UUID.randomUUID(), bad, "x", NutritionImport.Mode.ADD, null))).hasMessageContaining("INVALID_IMPORT");
            assertThat(journal.day(owner, date).meals()).hasSize(4);
        } finally { jdbc.update("DELETE FROM users WHERE id=?", owner); }
    }
}

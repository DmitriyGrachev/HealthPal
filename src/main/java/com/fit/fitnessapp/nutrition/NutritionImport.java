package com.fit.fitnessapp.nutrition;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.time.Instant;
import java.util.*;
@org.springframework.modulith.NamedInterface("journal-import")
public interface NutritionImport {
    enum Mode { ADD, REPLACE }
    record Row(int number, String externalId, MealDraft draft, FoodSpec.Macros totals) {}
    record RowError(int number, String message) {}
    record Batch(UUID id, long version, boolean active, boolean identified, int rowCount, Instant createdAt) {}
    record Preview(String fileHash, String stateHash, boolean identified, boolean alreadyImported,
                   boolean needsDecision, List<Row> rows, List<RowError> errors, List<Batch> batches) {}
    record Confirmation(UUID commandId, String csv, String stateHash, Mode mode, UUID replaceImportId) {
        @JsonAnySetter public void unknown(String key, Object value) { FoodSpec.invalid(); }
    }
    Preview preview(Long owner, String csv);
    NutritionJournal.Receipt confirm(Long owner, UUID epoch, Confirmation command);
    List<Batch> batches(Long owner);
}

package com.fit.fitnessapp.nutrition.application.service;

import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.nutrition.application.port.out.NutritionJournalRepository;
import com.fit.fitnessapp.nutrition.domain.*;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;
import static com.fit.fitnessapp.nutrition.application.port.out.NutritionJournalRepository.*;

@Service
public class NutritionJournalImportService implements NutritionImport {
    private final NutritionJournalRepository repository;
    private final NutritionJournalService journal;
    private final Clock clock;
    public NutritionJournalImportService(NutritionJournalRepository repository, NutritionJournalService journal, Clock clock) {
        this.repository = repository; this.journal = journal; this.clock = clock;
    }
    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview(Long owner, String csv) { return inspect(owner, csv); }
    private Preview inspect(Long owner, String csv) {
        var parsed = NutritionJournalCsv.parse(csv);
        List<RowError> errors = new ArrayList<>(parsed.errors());
        for (var row : parsed.rows()) try { journal.validateDate(owner, row.draft().date()); }
        catch (NutritionJournalFailure ex) { errors.add(new RowError(row.number(), "Выбери выполненный день, не позже сегодняшнего.")); }
        String fileHash = DigestUtils.sha256Hex(csv == null ? "" : csv);
        var imports = repository.imports(owner);
        return new Preview(fileHash, NutritionJournalJson.hash(new PreviewState(fileHash, imports)), parsed.identified(),
                imports.stream().anyMatch(i -> i.fileHash().equals(fileHash)), !parsed.identified() && imports.stream().anyMatch(i -> !i.identified() && i.active()),
                parsed.rows(), List.copyOf(errors), imports.stream().map(this::view).toList());
    }
    private record PreviewState(String fileHash, List<ImportState> imports) {}
    @Override @Transactional
    public NutritionJournal.Receipt confirm(Long owner, UUID epoch, Confirmation command) {
        if (command == null || command.commandId() == null || command.csv() == null || command.csv().length() > 1_048_576
                || command.stateHash() == null || command.mode() != Mode.REPLACE && command.replaceImportId() != null) fail("INVALID_IMPORT");
        if (owner == null || !repository.lockOwner(owner, epoch)) fail("NOT_FOUND");
        String fingerprint = NutritionJournalJson.hash(command);
        var previous = repository.operation(owner, command.commandId());
        if (previous.isPresent()) {
            if (!previous.get().fingerprint().equals(fingerprint)) fail("COMMAND_ID_REUSED");
            return previous.get().receipt();
        }
        var preview = inspect(owner, command.csv());
        if (!preview.errors().isEmpty()) fail("INVALID_IMPORT");
        var imports = repository.imports(owner);
        var exact = imports.stream().filter(i -> i.fileHash().equals(preview.fileHash())).findFirst();
        if (exact.isPresent()) return receipt(owner, fingerprint, command.commandId(), exact.get());
        if (!preview.stateHash().equals(command.stateHash())) fail("IMPORT_PREVIEW_CHANGED");
        if (preview.needsDecision() && command.mode() == null) fail("IMPORT_MODE_REQUIRED");
        SortedSet<LocalDate> changedDates = new TreeSet<>();
        if (command.mode() == Mode.REPLACE) {
            if (preview.identified() || command.replaceImportId() == null) fail("INVALID_IMPORT");
            var target = imports.stream().filter(i -> i.id().equals(command.replaceImportId())).findFirst().orElseThrow(() -> new NutritionJournalFailure("NOT_FOUND"));
            if (!target.active() || target.identified()) fail("IMPORT_PREVIEW_CHANGED");
            for (var meal : repository.importedMeals(owner, target.id())) {
                repository.saveMeal(owner, new MealState(meal.id(), meal.version() + 1, true, meal.origin(), meal.importId(), meal.externalId(), meal.draft()));
                changedDates.add(meal.draft().date());
            }
            repository.saveImport(owner, new ImportState(target.id(), target.fileHash(), target.version() + 1, false, false, target.rowCount(), target.createdAt()));
        }
        var batch = new ImportState(UUID.randomUUID(), preview.fileHash(), 1, true, preview.identified(), preview.rows().size(), clock.instant());
        repository.saveImport(owner, batch);
        for (var row : preview.rows()) {
            var existing = row.externalId() == null ? null : repository.externalMeal(owner, row.externalId()).orElse(null);
            if (existing != null && !existing.deleted() && existing.draft().equals(row.draft())) continue;
            if (existing != null) changedDates.add(existing.draft().date());
            changedDates.add(row.draft().date());
            repository.saveMeal(owner, new MealState(existing == null ? UUID.randomUUID() : existing.id(), existing == null ? 1 : existing.version() + 1,
                    false, "USER_FILE", batch.id(), row.externalId(), row.draft()));
        }
        journal.publishDays(owner, epoch, changedDates);
        return receipt(owner, fingerprint, command.commandId(), batch);
    }
    private NutritionJournal.Receipt receipt(Long owner, String fingerprint, UUID commandId, ImportState batch) {
        var receipt = new NutritionJournal.Receipt(commandId, "IMPORT", batch.id(), batch.version(), null, false);
        repository.record(owner, fingerprint, null, receipt); return receipt;
    }
    @Override @Transactional(readOnly = true) public List<Batch> batches(Long owner) { return repository.imports(owner).stream().map(this::view).toList(); }
    private Batch view(ImportState state) { return new Batch(state.id(), state.version(), state.active(), state.identified(), state.rowCount(), state.createdAt()); }
    private static void fail(String code) { throw new NutritionJournalFailure(code); }
}

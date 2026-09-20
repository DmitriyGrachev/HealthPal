package com.fit.fitnessapp.workout.adapter.in.web;

import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.workout.WorkoutJournal;
import com.fit.fitnessapp.workout.application.port.in.ImportWorkoutUseCase;
import com.fit.fitnessapp.workout.domain.WorkoutJournalFailure;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

@RestController @Profile("local") @RequestMapping("/web-api/workouts")
public class WorkoutJournalController {
    private final CurrentUserApi current;
    private final WorkoutJournal journal;
    private final ImportWorkoutUseCase imports;
    public WorkoutJournalController(CurrentUserApi current, WorkoutJournal journal, ImportWorkoutUseCase imports) {
        this.current = current; this.journal = journal; this.imports = imports;
    }
    @GetMapping public List<WorkoutJournal.Entry> list(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return journal.list(current.getCurrentUserId(), from, to);
    }
    @GetMapping("/day") public WorkoutJournal.Day day(@RequestParam(required = false) LocalDate date) {
        return journal.day(current.getCurrentUserId(), date);
    }
    @PostMapping("/commands") public WorkoutJournal.Receipt command(@RequestBody WorkoutJournal.Command command) {
        var identity = current.getCurrentIdentity();
        return journal.execute(identity.userId(), identity.lifecycleEpoch(), command);
    }
    @GetMapping("/commands/{id}") public WorkoutJournal.Receipt receipt(@PathVariable UUID id) {
        return journal.receipt(current.getCurrentUserId(), id).orElseThrow(() -> new WorkoutJournalFailure("COMMAND_NOT_OBSERVED"));
    }
    @PostMapping(value = "/import/jefit", consumes = "multipart/form-data")
    public WorkoutImportResponse importJefit(@RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > 1_048_576) throw new WorkoutJournalFailure("INVALID_IMPORT_FILE");
        var identity = current.getCurrentIdentity();
        try (var input = file.getInputStream()) {
            var result = imports.importWorkouts(input, "jefit", identity.userId(), identity.lifecycleEpoch());
            return new WorkoutImportResponse(result.warnings().isEmpty() ? "COMPLETED" : "COMPLETED_WITH_WARNINGS", "jefit",
                    result.importedCount(), result.changedCount(), result.skippedCount(), result.warnings());
        }
    }
}

package com.fit.fitnessapp.nutrition.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.*;

@RestController @Profile("local") @RequestMapping("/web-api/nutrition")
public class PersonalNutritionController {
    private final CurrentUserApi current;
    private final NutritionJournal journal;
    private final NutritionImport imports;
    public PersonalNutritionController(CurrentUserApi current, NutritionJournal journal, NutritionImport imports) {
        this.current = current; this.journal = journal; this.imports = imports;
    }
    @GetMapping("/days/{date}") public NutritionJournal.Day day(@PathVariable LocalDate date) { return journal.day(current.getCurrentUserId(), date); }
    @GetMapping("/meals") public List<NutritionJournal.Meal> meals(@RequestParam LocalDate from, @RequestParam LocalDate to) { return journal.meals(current.getCurrentUserId(), from, to); }
    @GetMapping("/meals/{id}") public NutritionJournal.Meal meal(@PathVariable UUID id) { return journal.meal(current.getCurrentUserId(), id); }
    @GetMapping("/foods") public List<NutritionJournal.Food> foods(@RequestParam(defaultValue = "") String q) { return journal.foods(current.getCurrentUserId(), q); }
    @PostMapping("/commands") public NutritionJournal.Receipt command(@RequestBody NutritionJournal.Command command) {
        var identity = current.getCurrentIdentity(); return journal.execute(identity.userId(), identity.lifecycleEpoch(), command);
    }
    @GetMapping("/commands/{id}") public NutritionJournal.Receipt receipt(@PathVariable UUID id) { return journal.receipt(current.getCurrentUserId(), id).orElseThrow(() -> new NutritionJournalFailure("COMMAND_NOT_OBSERVED")); }
    public record PreviewRequest(String csv) { @JsonAnySetter public void unknown(String key, Object value) { FoodSpec.invalid(); } }
    @PostMapping("/imports/preview") public NutritionImport.Preview preview(@RequestBody PreviewRequest request) { return imports.preview(current.getCurrentUserId(), request.csv()); }
    @PostMapping("/imports/confirm") public NutritionJournal.Receipt confirm(@RequestBody NutritionImport.Confirmation command) {
        var identity = current.getCurrentIdentity(); return imports.confirm(identity.userId(), identity.lifecycleEpoch(), command);
    }
    @GetMapping("/imports") public List<NutritionImport.Batch> batches() { return imports.batches(current.getCurrentUserId()); }
}

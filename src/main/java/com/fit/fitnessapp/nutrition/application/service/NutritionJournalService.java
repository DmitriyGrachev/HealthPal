package com.fit.fitnessapp.nutrition.application.service;

import com.fit.fitnessapp.api.UserDateTransactionLock;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.nutrition.application.port.out.NutritionJournalRepository;
import com.fit.fitnessapp.nutrition.domain.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import static com.fit.fitnessapp.nutrition.application.port.out.NutritionJournalRepository.*;

@Service
public class NutritionJournalService implements NutritionJournal {
    private final NutritionJournalRepository repository;
    private final OwnerContextQuery owners;
    private final UserDateTransactionLock locks;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    public NutritionJournalService(NutritionJournalRepository repository, OwnerContextQuery owners, UserDateTransactionLock locks,
                                   ApplicationEventPublisher events, Clock clock) {
        this.repository = repository; this.owners = owners; this.locks = locks; this.events = events; this.clock = clock;
    }
    @Override @Transactional
    public Receipt execute(Long owner, UUID epoch, Command command) {
        validateShape(command);
        if (owner == null || !repository.lockOwner(owner, epoch)) fail("NOT_FOUND");
        String hash = NutritionJournalJson.hash(command);
        var prior = repository.operation(owner, command.commandId());
        if (prior.isPresent()) {
            if (!prior.get().fingerprint().equals(hash)) fail("COMMAND_ID_REUSED");
            return prior.get().receipt();
        }
        if (command.action() == Action.UNDO) return undo(owner, epoch, command, hash);
        if (command.action() == Action.SET_COMPLETE) {
            validateDate(owner, command.date());
            var before = repository.day(owner, command.date());
            requireVersion(before.version(), command.expectedVersion());
            publishDay(owner, epoch, command.date(), command.complete());
            return record(owner, hash, new Before(null, null, before), new Receipt(command.commandId(), command.action().name(), null,
                    repository.day(owner, command.date()).version(), command.date(), true));
        }
        boolean food = command.action().name().endsWith("_FOOD");
        boolean create = command.action() == Action.CREATE_FOOD || command.action() == Action.CREATE_MEAL;
        boolean delete = command.action() == Action.DELETE_FOOD || command.action() == Action.DELETE_MEAL;
        UUID target = create ? UUID.randomUUID() : command.targetId();
        if (food) {
            var before = create ? null : foodState(owner, target);
            if (before != null) { if (before.deleted()) fail("NOT_FOUND"); requireVersion(before.version(), command.expectedVersion()); }
            FoodSpec spec = delete ? before.spec() : command.food(); spec.validate();
            long version = before == null ? 1 : before.version() + 1;
            repository.saveFood(owner, new FoodState(target, version, delete, spec));
            return record(owner, hash, new Before(null, before, null), new Receipt(command.commandId(), command.action().name(), target, version, null, true));
        }
        var before = create ? null : mealState(owner, target);
        if (before != null) {
            if (before.deleted()) fail("NOT_FOUND");
            if (!before.origin().equals("HEALTHPAL")) fail("READ_ONLY_SOURCE");
            requireVersion(before.version(), command.expectedVersion());
        }
        MealDraft draft = delete ? before.draft() : command.meal(); draft.validate(); validateDate(owner, draft.date());
        long version = before == null ? 1 : before.version() + 1;
        repository.saveMeal(owner, new MealState(target, version, delete, "HEALTHPAL", null, null, draft));
        SortedSet<LocalDate> dates = new TreeSet<>(List.of(draft.date()));
        if (before != null) dates.add(before.draft().date());
        publishDays(owner, epoch, dates);
        return record(owner, hash, new Before(before, null, null), new Receipt(command.commandId(), command.action().name(), target, version, draft.date(), true));
    }
    private Receipt undo(Long owner, UUID epoch, Command command, String hash) {
        var old = repository.operation(owner, command.undoCommandId()).orElseThrow(() -> new NutritionJournalFailure("NOT_FOUND"));
        var receipt = old.receipt();
        if (!receipt.undoable()) fail("UNDO_CONFLICT");
        Action action = Action.valueOf(receipt.action());
        long version; LocalDate date = receipt.date(); Before before;
        if (action == Action.SET_COMPLETE) {
            var current = repository.day(owner, date);
            if (current.version() != receipt.afterVersion()) fail("UNDO_CONFLICT");
            before = new Before(null, null, current);
            publishDay(owner, epoch, date, old.before().day().complete());
            version = repository.day(owner, date).version();
        } else if (action.name().endsWith("_FOOD")) {
            var current = foodState(owner, receipt.targetId());
            if (current.version() != receipt.afterVersion()) fail("UNDO_CONFLICT");
            var restore = old.before().food(); version = current.version() + 1;
            before = new Before(null, current, null);
            repository.saveFood(owner, new FoodState(current.id(), version, restore == null || restore.deleted(), restore == null ? current.spec() : restore.spec()));
        } else {
            var current = mealState(owner, receipt.targetId());
            if (current.version() != receipt.afterVersion()) fail("UNDO_CONFLICT");
            var restore = old.before().meal(); version = current.version() + 1;
            before = new Before(current, null, null);
            var draft = restore == null ? current.draft() : restore.draft(); date = draft.date();
            repository.saveMeal(owner, new MealState(current.id(), version, restore == null || restore.deleted(), "HEALTHPAL", null, null, draft));
            publishDays(owner, epoch, new TreeSet<>(List.of(current.draft().date(), draft.date())));
        }
        return record(owner, hash, before, new Receipt(command.commandId(), Action.UNDO.name(), receipt.targetId(), version, date, false));
    }
    private Receipt record(Long owner, String hash, Before before, Receipt receipt) { repository.record(owner, hash, before, receipt); return receipt; }
    private MealState mealState(Long owner, UUID id) { return repository.meal(owner, id).orElseThrow(() -> new NutritionJournalFailure("NOT_FOUND")); }
    private FoodState foodState(Long owner, UUID id) { return repository.food(owner, id).orElseThrow(() -> new NutritionJournalFailure("NOT_FOUND")); }
    void validateDate(Long owner, LocalDate date) {
        if (date == null || date.isBefore(LocalDate.of(1900, 1, 1))) fail("INVALID_NUTRITION");
        if (date.isAfter(LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone()))))) fail("FUTURE_MEAL");
    }
    void publishDays(Long owner, UUID epoch, SortedSet<LocalDate> dates) {
        for (var date : dates) publishDay(owner, epoch, date, repository.day(owner, date).complete());
    }
    private void publishDay(Long owner, UUID epoch, LocalDate date, boolean complete) {
        if (locks.lockAndReadLifecycleEpoch(owner, date).filter(epoch::equals).isEmpty()) fail("NOT_FOUND");
        var old = repository.day(owner, date);
        var meals = repository.meals(owner, date, date);
        var values = meals.stream().sorted(Comparator.comparing(MealState::id)).map(m -> new CanonicalMeal(m.id(), m.origin(), m.draft())).toList();
        String hash = NutritionJournalJson.hash(new CanonicalDay(complete, values));
        var changed = new DayState(date, old.version() + 1, complete, complete || !meals.isEmpty(), hash, epoch, clock.instant().truncatedTo(ChronoUnit.MICROS));
        repository.saveDay(owner, changed);
        events.publishEvent(new NutritionJournalChangedEvent(owner, epoch, date, changed.version(), changed.present(), hash, changed.updatedAt()));
    }
    private record CanonicalMeal(UUID id, String origin, MealDraft draft) {}
    private record CanonicalDay(boolean complete, List<CanonicalMeal> meals) {}
    private Meal view(MealState state) {
        return new Meal(state.id(), state.version(), state.origin(), state.importId(), state.externalId(), state.draft(), state.draft().lines().stream().map(NutritionJournalMath::line).toList());
    }
    @Override @Transactional(readOnly = true) public Optional<Receipt> receipt(Long owner, UUID id) { return repository.operation(owner, id).map(Operation::receipt); }
    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) public Day day(Long owner, LocalDate date) {
        if (date == null) date = LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone())));
        var entries = meals(owner, date, date); var state = repository.day(owner, date);
        var lines = entries.stream().flatMap(e -> e.lineTotals().stream()).toList();
        return new Day(date, state.version(), state.complete(), entries, new Totals(total(lines, FoodSpec.Macros::kcal), total(lines, FoodSpec.Macros::proteinG),
                total(lines, FoodSpec.Macros::fatG), total(lines, FoodSpec.Macros::carbsG), lines.size(), entries.size()));
    }
    private Nutrient total(List<FoodSpec.Macros> lines, Function<FoodSpec.Macros, BigDecimal> value) {
        BigDecimal sum = BigDecimal.ZERO; int missing = 0;
        for (var line : lines) { var number = value.apply(line); if (number == null) missing++; else sum = sum.add(number); }
        return new Nutrient(sum, missing);
    }
    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) public List<Meal> meals(Long owner, LocalDate from, LocalDate to) {
        period(from, to); return repository.meals(owner, from, to).stream().map(this::view).toList();
    }
    @Override @Transactional(readOnly = true) public Meal meal(Long owner, UUID id) {
        var state = mealState(owner, id); if (state.deleted()) fail("NOT_FOUND"); return view(state);
    }
    @Override @Transactional(readOnly = true) public List<Food> foods(Long owner, String search) {
        if (search != null && search.length() > 100) fail("INVALID_NUTRITION");
        return repository.foods(owner, search == null ? "" : search.trim()).stream().map(f -> new Food(f.id(), f.version(), f.spec())).toList();
    }
    @Override @Transactional(readOnly = true) public Optional<Food> food(Long owner, UUID id) {
        return repository.food(owner,id).filter(f -> !f.deleted()).map(f -> new Food(f.id(),f.version(),f.spec()));
    }
    @Override @Transactional(readOnly = true) public List<Source> sources(Long owner, LocalDate from, LocalDate to) {
        period(from, to); return repository.days(owner, from, to).stream().map(d -> new Source(d.date(), d.version(), d.present(), d.hash(), d.epoch(), d.updatedAt())).toList();
    }
    private void period(LocalDate from, LocalDate to) { if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 365) fail("INVALID_PERIOD"); }
    private void requireVersion(long actual, Long expected) { if (expected == null || expected != actual) fail("VERSION_CONFLICT"); }
    private void validateShape(Command c) {
        if (c == null || c.commandId() == null || c.action() == null) fail("INVALID_NUTRITION");
        boolean target = c.targetId() != null && c.expectedVersion() != null && c.expectedVersion() > 0;
        boolean newTarget = c.targetId() == null && c.expectedVersion() == null;
        boolean extra = c.date() == null && c.complete() == null && c.undoCommandId() == null;
        boolean valid = switch (c.action()) {
            case CREATE_MEAL -> newTarget && c.meal() != null && c.food() == null && extra;
            case UPDATE_MEAL -> target && c.meal() != null && c.food() == null && extra;
            case DELETE_MEAL, DELETE_FOOD -> target && c.meal() == null && c.food() == null && extra;
            case CREATE_FOOD -> newTarget && c.food() != null && c.meal() == null && extra;
            case UPDATE_FOOD -> target && c.food() != null && c.meal() == null && extra;
            case SET_COMPLETE -> c.targetId() == null && c.expectedVersion() != null && c.expectedVersion() >= 0 && c.date() != null && c.complete() != null && c.food() == null && c.meal() == null && c.undoCommandId() == null;
            case UNDO -> newTarget && c.meal() == null && c.food() == null && c.date() == null && c.complete() == null && c.undoCommandId() != null;
        };
        if (!valid) fail("INVALID_NUTRITION");
    }
    private static void fail(String code) { throw new NutritionJournalFailure(code); }
}

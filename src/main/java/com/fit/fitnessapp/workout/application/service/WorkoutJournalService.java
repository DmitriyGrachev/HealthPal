package com.fit.fitnessapp.workout.application.service;

import com.fit.fitnessapp.api.ChangeType;
import com.fit.fitnessapp.api.UserDateTransactionLock;
import com.fit.fitnessapp.api.WorkoutImportedEvent;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.workout.WorkoutDraft;
import com.fit.fitnessapp.workout.WorkoutJournal;
import com.fit.fitnessapp.workout.application.port.out.*;
import com.fit.fitnessapp.workout.domain.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.fit.fitnessapp.workout.application.port.out.WorkoutJournalRepository.*;

@Service
public class WorkoutJournalService implements WorkoutJournal, WorkoutJournalDayQuery {
    private final WorkoutJournalRepository repository;
    private final WorkoutSourceStatePort sourceStates;
    private final UserDateTransactionLock locks;
    private final OwnerContextQuery owners;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public WorkoutJournalService(WorkoutJournalRepository repository, WorkoutSourceStatePort sourceStates,
                                 UserDateTransactionLock locks, OwnerContextQuery owners, ApplicationEventPublisher events, Clock clock) {
        this.repository = repository; this.sourceStates = sourceStates; this.locks = locks;
        this.owners = owners; this.events = events; this.clock = clock;
    }

    @Override @Transactional
    public Receipt execute(Long owner, UUID epoch, Command command) {
        validateShape(command);
        if (owner == null || !repository.lockOwner(owner, epoch)) fail("NOT_FOUND");
        String fingerprint = WorkoutJournalJson.hash(command);
        var previous = repository.operation(owner, command.commandId());
        if (previous.isPresent()) {
            if (!previous.get().fingerprint().equals(fingerprint)) fail("COMMAND_ID_REUSED");
            return previous.get().receipt();
        }
        if (command.action() == Action.UNDO) return undo(owner, command, fingerprint);
        State before = command.action() == Action.CREATE ? null : state(owner, command.targetKey());
        if (before != null && (before.content().deleted() || !revision(before).equals(command.expectedRevision()))) fail("VERSION_CONFLICT");
        if (command.draft() != null) {
            command.draft().validate();
            LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone())));
            if (command.draft().date().isAfter(today)) fail("FUTURE_WORKOUT");
        }
        String key = before == null ? "NATIVE:" + UUID.randomUUID() : before.content().key();
        SortedSet<LocalDate> dates = new TreeSet<>();
        if (before != null) dates.add(before.content().draft().date());
        if (command.draft() != null) dates.add(command.draft().date());
        fence(owner, dates);
        if (command.action() == Action.SET_COUNTED) {
            validateDuplicate(owner, before, command.counted(), command.duplicateOf());
            repository.saveSelection(owner, key, new Selection(before.selection().version() + 1, command.counted(), command.duplicateOf()));
        } else {
            if (before != null && !key.startsWith("NATIVE:")) fail("READ_ONLY_SOURCE");
            WorkoutDraft draft = command.draft() == null ? before.content().draft() : command.draft();
            repository.saveNative(owner, new Content(key, "HEALTHPAL", before == null ? 1 : before.content().version() + 1,
                    command.action() == Action.DELETE, draft, null));
            if (before != null && !before.content().draft().date().equals(draft.date()) && before.selection().duplicateOf() != null)
                repository.saveSelection(owner, key, new Selection(before.selection().version() + 1, before.selection().counted(), null));
        }
        return finish(owner, command, fingerprint, before, key, dates, true);
    }

    private Receipt undo(Long owner, Command command, String fingerprint) {
        var old = repository.operation(owner, command.undoCommandId()).orElseThrow(() -> new WorkoutJournalFailure("NOT_FOUND"));
        if (!old.receipt().undoable()) fail("UNDO_CONFLICT");
        String key = old.receipt().targetKey();
        State current = state(owner, key);
        if (!revision(current).equals(old.receipt().afterRevision())) fail("UNDO_CONFLICT");
        SortedSet<LocalDate> dates = new TreeSet<>();
        dates.add(current.content().draft().date());
        if (old.before() != null) dates.add(old.before().content().draft().date());
        fence(owner, dates);
        if (old.receipt().action() != Action.SET_COUNTED) {
            Content restore = old.before() == null ? current.content() : old.before().content();
            repository.saveNative(owner, new Content(key, "HEALTHPAL", current.content().version() + 1,
                    old.before() == null || restore.deleted(), restore.draft(), null));
        }
        Selection restoreSelection = old.before() == null ? Selection.initial() : old.before().selection();
        if (restoreSelection.duplicateOf() != null) validateDuplicate(owner, state(owner, key), restoreSelection.counted(), restoreSelection.duplicateOf());
        repository.saveSelection(owner, key, new Selection(current.selection().version() + 1, restoreSelection.counted(), restoreSelection.duplicateOf()));
        return finish(owner, command, fingerprint, current, key, dates, false);
    }

    private Receipt finish(Long owner, Command command, String fingerprint, State before, String key,
                           SortedSet<LocalDate> dates, boolean undoable) {
        Receipt receipt = new Receipt(command.commandId(), command.action(), key, revision(state(owner, key)),
                clock.instant().truncatedTo(ChronoUnit.MICROS), undoable);
        repository.record(owner, fingerprint, before, receipt);
        for (LocalDate date : dates) {
            var day = canonicalDay(owner, date);
            sourceStates.advance(owner, date, day.present() ? ChangeType.UPSERT : ChangeType.DELETE, day.contentHash())
                    .ifPresent(value -> events.publishEvent(WorkoutImportedEvent.forSourceState(value)));
        }
        return receipt;
    }
    private void fence(Long owner, SortedSet<LocalDate> dates) {
        for (LocalDate date : dates) if (locks.lockAndReadLifecycleEpoch(owner, date).isEmpty()) fail("NOT_FOUND");
    }
    private void validateDuplicate(Long owner, State state, boolean counted, String duplicateOf) {
        if (duplicateOf == null) return;
        if (counted || duplicateOf.equals(state.content().key())) fail("INVALID_DUPLICATE");
        State other = state(owner, duplicateOf);
        if (other.content().deleted() || !other.selection().counted()
                || !other.content().draft().date().equals(state.content().draft().date())) fail("INVALID_DUPLICATE");
    }
    private State state(Long owner, String key) {
        return new State(repository.content(owner, key).orElseThrow(() -> new WorkoutJournalFailure("NOT_FOUND")), repository.selection(owner, key));
    }
    private String revision(State state) { return WorkoutJournalJson.hash(state); }
    private Entry view(Long owner, Content content) {
        State state = new State(content, repository.selection(owner, content.key()));
        return new Entry(content.key(), content.origin(), content.key().startsWith("NATIVE:"), revision(state), content.version(),
                content.draft(), state.selection().counted(), state.selection().duplicateOf(), content.reportedCalories());
    }
    @Override @Transactional(readOnly = true)
    public Optional<Receipt> receipt(Long owner, UUID commandId) { return repository.operation(owner, commandId).map(StoredOperation::receipt); }

    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Entry> list(Long owner, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 365) fail("INVALID_PERIOD");
        return repository.contents(owner, from, to).stream().map(content -> view(owner, content)).toList();
    }

    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Entry> history(Long owner) {
        return repository.contents(owner, LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31))
                .stream().map(content -> view(owner, content)).toList();
    }

    @Override @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Day day(Long owner, LocalDate date) {
        if (date == null) date = LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone())));
        return summarize(date, list(owner, date, date));
    }
    public static Day summarize(LocalDate date, List<Entry> entries) {
        int sessions = 0, sets = 0, unknown = 0;
        long seconds = 0;
        BigDecimal volume = BigDecimal.ZERO;
        for (var entry : entries) {
            if (!entry.counted()) continue;
            sessions++;
            for (var exercise : entry.draft().exercises()) for (var set : exercise.sets()) {
                sets++;
                if (set.weightKg() == null) unknown++;
                else volume = volume.add(set.weightKg().multiply(BigDecimal.valueOf(set.reps())));
            }
            for (var cardio : entry.draft().cardio()) seconds += cardio.durationSeconds();
        }
        return new Day(date, entries, sessions, sets, volume, unknown, seconds);
    }
    @Override public WorkoutCanonicalDay canonicalDay(Long owner, LocalDate date) {
        List<Entry> entries = list(owner, date, date);
        // Imported database row IDs depend on insertion order, not source content.
        // Preserve native identity for citations while comparing imported days by their values.
        var canonical = entries.stream().map(entry -> new CanonicalContent(entry.editable() ? entry.key() : null,
                        entry.origin(), entry.draft(), entry.counted(), entry.duplicateOf(), entry.reportedCalories()))
                .map(WorkoutJournalJson::write).sorted().toList();
        return new WorkoutCanonicalDay(date, !entries.isEmpty(), WorkoutJournalJson.hash(canonical));
    }
    private record CanonicalContent(String nativeKey, String origin, WorkoutDraft draft, boolean counted,
                                    String duplicateOf, BigDecimal reportedCalories) {}

    private void validateShape(Command c) {
        if (c == null || c.commandId() == null || c.action() == null) fail("INVALID_REQUEST");
        boolean target = c.targetKey() != null && c.expectedRevision() != null && c.expectedRevision().matches("[a-f0-9]{64}");
        boolean cleanChoice = c.counted() == null && c.duplicateOf() == null;
        boolean valid = switch (c.action()) {
            case CREATE -> c.targetKey() == null && c.expectedRevision() == null && c.draft() != null && cleanChoice && c.undoCommandId() == null;
            case UPDATE -> target && c.draft() != null && cleanChoice && c.undoCommandId() == null;
            case DELETE -> target && c.draft() == null && cleanChoice && c.undoCommandId() == null;
            case SET_COUNTED -> target && c.draft() == null && c.counted() != null && c.undoCommandId() == null;
            case UNDO -> c.targetKey() == null && c.expectedRevision() == null && c.draft() == null && cleanChoice && c.undoCommandId() != null;
        };
        if (!valid) fail("INVALID_REQUEST");
    }
    private static void fail(String code) { throw new WorkoutJournalFailure(code); }
}

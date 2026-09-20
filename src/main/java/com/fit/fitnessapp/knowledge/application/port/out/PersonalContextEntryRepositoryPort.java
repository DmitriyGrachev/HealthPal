package com.fit.fitnessapp.knowledge.application.port.out;

import com.fit.fitnessapp.knowledge.domain.*;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Receipt;
import java.time.*;
import java.util.*;

public interface PersonalContextEntryRepositoryPort {
    boolean lockOwner(Long owner);
    Optional<PersonalContextEntry> find(Long owner, UUID id);
    List<PersonalContextEntry> all(Long owner);
    void create(PersonalContextEntry entry);
    void save(Long owner, UUID entryId, long expectedVersion, Instant now, List<PersonalEntrySegment> desired);
    List<PersonalEntrySegment> revisions(Long owner, UUID entryId);
    Optional<Operation> operation(Long owner, UUID commandId);
    List<Operation> history(Long owner, UUID entryId, long beforeVersion, int limit);
    void record(Operation operation);
    boolean forgotten(Long owner, UUID entryId);
    void forget(Long owner, UUID entryId, Operation deletion);
    record Operation(Long owner, String fingerprint, Receipt receipt, UUID compensates) {}
}

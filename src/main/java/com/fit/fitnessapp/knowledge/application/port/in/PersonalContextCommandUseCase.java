package com.fit.fitnessapp.knowledge.application.port.in;

import java.time.*;
import java.util.*;

@org.springframework.modulith.NamedInterface("personal-command-api")
public interface PersonalContextCommandUseCase {
    Receipt execute(Long owner, Command command);
    Optional<Receipt> receipt(Long owner, UUID commandId);
    Preview preview(Long owner, Command command);
    enum Action { CREATE, CHANGE, CORRECT, RETIRE, FORGET, UNDO }
    record Command(UUID commandId, Action action, UUID entryId, long expectedEntryVersion, UUID segmentId,
            UUID operationId, String key, String value, LocalDate fromDate, LocalDate untilDateExclusive,
            String timeZone, Long legacyNoteId, boolean append) {
        public Command {
            if (commandId == null || action == null || expectedEntryVersion < 0)
                throw new IllegalArgumentException("Invalid command");
            if (value != null) value = value.trim().replaceAll("\\s+", " ");
        }
    }
    record Receipt(UUID operationId, UUID commandId, UUID entryId, String action, String outcome,
            long beforeVersion, long afterVersion, List<Long> beforeClaims, List<Long> afterClaims,
            Instant committedAt, boolean undoEligibleAtCommit, Instant affectedFrom, Instant affectedUntil) {}
    record Preview(List<Period> before, List<Period> after) {}
    record Period(UUID segmentId, String value, LocalDate fromDate, LocalDate untilDateExclusive,
            String timeZone, String untilTimeZone, Instant validFrom, Instant validUntil) {}
}

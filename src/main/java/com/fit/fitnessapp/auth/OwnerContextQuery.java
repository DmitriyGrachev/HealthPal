package com.fit.fitnessapp.auth;

import java.time.*;
import java.util.*;

@org.springframework.modulith.NamedInterface("personal-read")
public interface OwnerContextQuery {
    Owner read(Long owner);
    List<Note> notes(Long owner, Long beforeId, int limit);
    Optional<Note> note(Long owner, Long id);
    record Owner(Long id, String timeZone, UUID lifecycleEpoch) {}
    record Note(Long id, String content, LocalDate relatedDate, Instant recordedAt) {}
}

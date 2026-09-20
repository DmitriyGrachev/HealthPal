package com.fit.fitnessapp.workout.application.port.out;

import com.fit.fitnessapp.workout.domain.WorkoutCanonicalDay;
import java.time.LocalDate;

/** Canonical union of imported content, native sessions and local counting choices. */
public interface WorkoutJournalDayQuery {
    WorkoutCanonicalDay canonicalDay(Long owner, LocalDate date);
}

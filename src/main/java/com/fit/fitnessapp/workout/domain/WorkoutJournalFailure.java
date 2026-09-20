package com.fit.fitnessapp.workout.domain;

public class WorkoutJournalFailure extends RuntimeException {
    public WorkoutJournalFailure(String code) { super(code); }
    public String code() { return getMessage(); }
}

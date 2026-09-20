package com.fit.fitnessapp.experiment.application.port.in;
public class PersonalGoalFailure extends RuntimeException {
    private final String code;
    public PersonalGoalFailure(String code) { super(code); this.code=code; }
    public String code() { return code; }
}

package com.fit.fitnessapp.knowledge.context;

/** Stable failure code at the personal-context read and publication boundary. */
public class PersonalContextFailure extends RuntimeException {
    private final String code;
    public PersonalContextFailure(String code) { super(code); this.code = code; }
    public String code() { return code; }
}

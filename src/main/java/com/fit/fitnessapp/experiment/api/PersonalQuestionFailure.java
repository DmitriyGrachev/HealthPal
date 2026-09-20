package com.fit.fitnessapp.experiment.api;
/** Stable public failure shared by the question boundary and its context SPI. */
public class PersonalQuestionFailure extends RuntimeException {
    private final String code;
    public PersonalQuestionFailure(String code){super(code);this.code=code;}
    public String code(){return code;}
}

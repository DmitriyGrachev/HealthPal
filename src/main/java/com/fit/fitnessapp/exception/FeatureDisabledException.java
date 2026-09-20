package com.fit.fitnessapp.exception;

public class FeatureDisabledException extends RuntimeException {
    private final String code;
    public FeatureDisabledException(String feature) {
        super(feature + " is disabled in this installation");
        this.code = feature + "_DISABLED";
    }
    public String code() { return code; }
}

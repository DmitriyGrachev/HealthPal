package com.fit.fitnessapp.api;
public interface ChatCapabilityQuery {
    Capability capability();
    record Capability(String state, String processingMode, String provider, String model) {
        public boolean ready() { return "READY".equals(state); }
    }
}

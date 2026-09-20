package com.fit.fitnessapp.auth.domain;

import java.util.List;

public record LocalSetupStatus(State state, List<Mode> allowedModes, String reasonCode) {
    public enum State { SETUP_REQUIRED, EXISTING_ACCOUNT_REQUIRED, OWNER_SELECTION_REQUIRED, READY, RECOVERY_REQUIRED }
    public enum Mode { CREATE, USE_EXISTING }
    public static LocalSetupStatus of(State state) {
        return new LocalSetupStatus(state, switch (state) {
            case SETUP_REQUIRED -> List.of(Mode.CREATE);
            case EXISTING_ACCOUNT_REQUIRED -> List.of(Mode.USE_EXISTING);
            default -> List.of();
        }, switch (state) {
            case OWNER_SELECTION_REQUIRED -> "EXISTING_OWNER_SELECTION_REQUIRED";
            case RECOVERY_REQUIRED -> "OWNER_RECOVERY_REQUIRED";
            default -> null;
        });
    }
}

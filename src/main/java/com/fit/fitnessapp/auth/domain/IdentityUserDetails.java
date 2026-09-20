package com.fit.fitnessapp.auth.domain;

import org.springframework.security.core.userdetails.UserDetails;
import java.util.UUID;

public interface IdentityUserDetails extends UserDetails {
    Long getId();
    UUID getLifecycleEpoch();
}

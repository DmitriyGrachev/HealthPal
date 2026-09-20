package com.fit.fitnessapp.auth;

@org.springframework.modulith.NamedInterface("current-user")
public interface CurrentUserApi {
    record Identity(Long userId,java.util.UUID lifecycleEpoch) {}
    Identity getCurrentIdentity();
    Long getCurrentUserId();
    String getCurrentUserEmail();
    void findUserById (Long userId);
}

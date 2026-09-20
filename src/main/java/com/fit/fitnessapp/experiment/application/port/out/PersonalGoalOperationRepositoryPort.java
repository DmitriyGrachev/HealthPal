package com.fit.fitnessapp.experiment.application.port.out;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.Receipt;
import java.util.*;
public interface PersonalGoalOperationRepositoryPort {
    Optional<Stored> find(Long owner,UUID commandId);
    void insert(Long owner,String fingerprint,Receipt receipt,UUID compensates);
    record Stored(String fingerprint,Receipt receipt) {}
}

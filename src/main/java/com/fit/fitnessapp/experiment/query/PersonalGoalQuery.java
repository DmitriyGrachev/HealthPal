package com.fit.fitnessapp.experiment.query;

import java.time.*;
import java.util.*;

public interface PersonalGoalQuery {
    List<GoalView> all(Long owner);
    List<com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.Receipt> operations(Long owner);
    History context(Long owner,Instant from,Instant until,boolean point);
    record GoalView(Long id,String name,String type,String metric,Double minimum,Double maximum,String unit,
            LocalDate deadline,String status,boolean primary,long version,Long supersededGoalId,Instant updatedAt,
            Instant validFrom,Instant validUntil,boolean startKnown) {}
    record History(List<GoalView> goals,boolean incomplete) {}
}

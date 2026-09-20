package com.fit.fitnessapp.knowledge.context;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery.GoalView;
import com.fit.fitnessapp.nutrition.query.LegacyProfileQuery.Profile;
import java.time.*;
import java.util.*;
public record PersonalContextSnapshot(String scope,String timeZone,Instant assembledAt,LocalDate fromDate,LocalDate toDate,
        List<PersonalFactView> facts,List<PersonalFactView> requiredConstraints,List<PersonalFactView> events,
        List<PersonalFactView> plannedChanges,List<GoalView> goals,Profile legacyProfile,List<String> missingness,
        String snapshotVersion,int policyVersion,Instant nextValidityBoundary,boolean truncated,int omittedCount,boolean readyForAnswer) {}

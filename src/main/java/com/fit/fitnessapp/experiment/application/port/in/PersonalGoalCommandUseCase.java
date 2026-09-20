package com.fit.fitnessapp.experiment.application.port.in;

import java.time.*;
import java.util.*;
public interface PersonalGoalCommandUseCase {
    Receipt execute(Long owner,Command command);
    Optional<Receipt> receipt(Long owner,UUID commandId);
    enum Action { CHOOSE, REPLACE, COMPLETE, UNDO }
    record Parameters(String name,String type,String metric,Double minimum,Double maximum,String unit,LocalDate deadline) {
        public Parameters {
            if(name==null || name.isBlank() || type==null || metric==null)
                throw new IllegalArgumentException("Goal name, type and metric are required");
            if(name!=null) name=name.trim();
            if(unit!=null) unit=unit.trim();
        }
    }
    record Command(UUID commandId,Action action,Long goalId,long expectedGoalVersion,UUID operationId,Parameters parameters,String outcome) {
        public Command {
            if(commandId==null || action==null || expectedGoalVersion<0) throw new IllegalArgumentException("Invalid goal command");
        }
    }
    record Receipt(UUID operationId,UUID commandId,String action,Long goalId,Long previousGoalId,
            long beforeVersion,long afterVersion,Instant committedAt,boolean undoEligibleAtCommit) {}
}

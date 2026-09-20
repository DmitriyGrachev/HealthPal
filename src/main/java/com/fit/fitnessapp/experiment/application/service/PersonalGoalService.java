package com.fit.fitnessapp.experiment.application.service;

import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase;
import com.fit.fitnessapp.experiment.application.port.out.*;
import com.fit.fitnessapp.experiment.domain.*;
import com.fit.fitnessapp.experiment.api.GoalActivated;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class PersonalGoalService implements PersonalGoalCommandUseCase {
    private final GoalRepositoryPort goals;
    private final PersonalGoalOperationRepositoryPort operations;
    private final OwnerContextQuery owners;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json=new ObjectMapper();
    public PersonalGoalService(GoalRepositoryPort goals,PersonalGoalOperationRepositoryPort operations,OwnerContextQuery owners,
            Clock clock,ApplicationEventPublisher events) { this.goals=goals;this.operations=operations;this.owners=owners;this.clock=clock;this.events=events; }
    @Override @Transactional
    public Receipt execute(Long owner,Command c) {
        goals.lockOwner(owner);var identity=owners.read(owner);
        var fingerprint=hash(json.writeValueAsString(c));
        var previous=operations.find(owner,c.commandId());
        if(previous.isPresent()) {
            if(!previous.get().fingerprint().equals(fingerprint)) throw new PersonalGoalException("COMMAND_ID_REUSED");
            return previous.get().receipt();
        }
        Instant now=clock.instant().truncatedTo(ChronoUnit.MICROS);
        Goal current=goals.findAllGoalsByUserId(owner).stream().filter(g->g.primary() && g.status()==GoalStatus.ACTIVE).findFirst().orElse(null);
        if(c.action()==Action.CHOOSE) {
            if(current!=null) throw new PersonalGoalException("PRIMARY_GOAL_CHANGED");
            if(c.goalId()!=null || c.expectedGoalVersion()!=0) throw new PersonalGoalException("INVALID_COMMAND");
        } else if(current==null || !Objects.equals(current.id(),c.goalId()) || current.aggregateVersion()!=c.expectedGoalVersion())
            throw new PersonalGoalException("PRIMARY_GOAL_CHANGED");
        Long oldId=current==null?null:current.id();
        long oldVersion=current==null?0:current.aggregateVersion();
        Goal result;
        if(c.action()==Action.COMPLETE) {
            GoalStatus outcome;
            if("ACHIEVED".equals(c.outcome())) outcome=GoalStatus.ACHIEVED;
            else if("ABANDONED".equals(c.outcome())) outcome=GoalStatus.ABANDONED;
            else throw new PersonalGoalException("INVALID_GOAL_OUTCOME");
            transition(current,outcome,now); result=current;
        } else {
            Parameters parameters=c.parameters();
            if(c.action()==Action.UNDO) {
                if(c.operationId()==null) throw new PersonalGoalException("UNDO_CONFLICT");
                var undone=operations.find(owner,c.operationId()).orElseThrow(()->new PersonalGoalException("UNDO_CONFLICT")).receipt();
                if(!undone.undoEligibleAtCommit() || !undone.goalId().equals(current.id()) || undone.afterVersion()!=current.aggregateVersion())
                    throw new PersonalGoalException("UNDO_CONFLICT");
                var old=goals.findGoalByUserIdAndId(owner,undone.previousGoalId()).orElseThrow(()->new PersonalGoalException("UNDO_CONFLICT"));
                var target=old.targetRange();
                parameters=new Parameters(old.name(),old.type().name(),old.metric().name(),target==null?null:target.minimum(),
                        target==null?null:target.maximum(),target==null?null:target.unit(),old.deadline());
            }
            if(parameters==null) throw new PersonalGoalException("INVALID_GOAL");
            if(c.action()!=Action.UNDO && parameters.deadline()!=null
                    && parameters.deadline().isBefore(LocalDate.now(clock.withZone(ZoneId.of(identity.timeZone())))))
                throw new PersonalGoalException("INVALID_GOAL_DEADLINE");
            TargetRange target=parameters.minimum()==null && parameters.maximum()==null?null:
                    new TargetRange(parameters.minimum(),parameters.maximum(),parameters.unit());
            Goal draft=new Goal(null,owner,GoalType.valueOf(parameters.type()),parameters.name(),GoalMetric.valueOf(parameters.metric()),
                    target,GoalStatus.DRAFT,parameters.deadline(),0,GoalSource.USER,null,oldId,true,0,now,null,now);
            if(current!=null) transition(current,GoalStatus.SUPERSEDED,now);
            result=goals.insert(draft);transition(result,GoalStatus.ACTIVE,now);
            events.publishEvent(new GoalActivated(owner,result.id(),result.aggregateVersion(),result.type(),now));
        }
        var receipt=new Receipt(c.commandId(),c.commandId(),c.action().name(),result.id(),oldId,oldVersion,result.aggregateVersion(),now,c.action()==Action.REPLACE);
        operations.insert(owner,fingerprint,receipt,c.operationId());
        return operations.find(owner,c.commandId()).orElseThrow().receipt();
    }
    @Override @Transactional(readOnly=true)
    public Optional<Receipt> receipt(Long owner,UUID command) { return operations.find(owner,command).map(PersonalGoalOperationRepositoryPort.Stored::receipt); }
    private void transition(Goal goal,GoalStatus status,Instant when) {
        long version=goal.aggregateVersion();goal.transitionTo(status,version,when);
        if(!goals.updateTransition(goal.userId(),goal.id(),version,status.name(),goal.aggregateVersion(),goal.completedAt(),when))
            throw new PersonalGoalException("VERSION_CONFLICT");
    }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

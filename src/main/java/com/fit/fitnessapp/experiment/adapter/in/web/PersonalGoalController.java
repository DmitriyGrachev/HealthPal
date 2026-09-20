package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.*;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery;
import com.fit.fitnessapp.experiment.domain.PersonalGoalException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @Profile("local") @RequestMapping("/web-api")
public class PersonalGoalController {
    private final CurrentUserApi current;private final PersonalGoalCommandUseCase commands;private final PersonalGoalQuery goals;
    public PersonalGoalController(CurrentUserApi current,PersonalGoalCommandUseCase commands,PersonalGoalQuery goals){this.current=current;this.commands=commands;this.goals=goals;}
    public record Change(@NotNull UUID commandId,@PositiveOrZero Long expectedGoalVersion,Parameters parameters,String outcome) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("Unknown field");}
        Command command(Action action,Long id,UUID undo){return new Command(commandId,action,id,expectedGoalVersion==null?0:expectedGoalVersion,undo,parameters,outcome);}
    }
    @GetMapping("/goals") public List<PersonalGoalQuery.GoalView> all(){return goals.all(current.getCurrentUserId());}
    @GetMapping("/goal-operations") public List<Receipt> operations(){return goals.operations(current.getCurrentUserId());}
    @GetMapping("/goal-commands/{id}") public Receipt receipt(@PathVariable UUID id){return commands.receipt(current.getCurrentUserId(),id).orElseThrow(()->new PersonalGoalException("COMMAND_NOT_OBSERVED"));}
    @PostMapping("/goals") public Receipt create(@Valid @RequestBody Change c){return commands.execute(current.getCurrentUserId(),c.command(Action.CHOOSE,null,null));}
    @PostMapping("/goals/{id}/replacements") public Receipt replace(@PathVariable Long id,@Valid @RequestBody Change c){return commands.execute(current.getCurrentUserId(),c.command(Action.REPLACE,id,null));}
    @PostMapping("/goals/{id}/completion") public Receipt complete(@PathVariable Long id,@Valid @RequestBody Change c){return commands.execute(current.getCurrentUserId(),c.command(Action.COMPLETE,id,null));}
    @PostMapping("/goal-operations/{id}/undo") public Receipt undo(@PathVariable UUID id,@Valid @RequestBody Change c){
        var owner=current.getCurrentUserId();var prior=commands.receipt(owner,id).orElseThrow(()->new PersonalGoalException("GOAL_NOT_FOUND"));
        return commands.execute(owner,c.command(Action.UNDO,prior.goalId(),id));
    }
}

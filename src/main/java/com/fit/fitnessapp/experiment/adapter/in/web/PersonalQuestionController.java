package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.*;
import com.fit.fitnessapp.experiment.api.*;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.*;

@RestController @Profile("local") @RequestMapping("/web-api/questions")
public class PersonalQuestionController {
    private final CurrentUserApi current; private final PersonalQuestionUseCase questions; private final QuestionDecisionUseCase decisions; private final PersonalQuestionQuery query;
    public PersonalQuestionController(CurrentUserApi current,PersonalQuestionUseCase questions,QuestionDecisionUseCase decisions,PersonalQuestionQuery query){
        this.current=current;this.questions=questions;this.decisions=decisions;this.query=query;
    }
    public record Create(@NotNull UUID commandId,@NotBlank @Size(max=160) String title,@NotBlank @Size(max=4000) String problemStatement,
            List<QuestionContextReference> references,UUID conversationId) {
        @JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Edit(@NotNull UUID commandId,@NotNull @PositiveOrZero Long expectedVersion,@NotBlank @Size(max=160) String title,
            @NotBlank @Size(max=4000) String problemStatement,List<QuestionContextReference> references) {
        @JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Transition(@NotNull UUID commandId,@NotNull @PositiveOrZero Long expectedVersion) {
        @JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Link(@NotNull UUID commandId,@NotNull @PositiveOrZero Long expectedVersion,@NotNull UUID conversationId) {
        @JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Decide(@NotNull UUID commandId,@NotNull @PositiveOrZero Long expectedQuestionVersion,Long expectedCurrentDecisionId,
            @NotBlank String actionKind,@Size(max=2000) String actionText,@Size(max=2000) String reason,@NotNull LocalDate decisionDate,List<QuestionContextReference> references) {
        @JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    @GetMapping public List<PersonalQuestionQuery.Summary> list(
            @RequestParam(defaultValue="OPEN") String status,@RequestParam(defaultValue="50") int limit){
        if(!Set.of("OPEN","RESOLVED","ARCHIVED","RECENT").contains(status))throw new PersonalQuestionFailure("INVALID_REQUEST");
        return query.list(current.getCurrentUserId(),status,limit);
    }
    @GetMapping("/{id}") public Details details(@PathVariable Long id){return questions.details(current.getCurrentUserId(),id);}
    @GetMapping("/{id}/decisions") public List<DecisionDetails> history(@PathVariable Long id){return questions.details(current.getCurrentUserId(),id).decisions();}
    @GetMapping("/{id}/conversations") public List<UUID> conversations(@PathVariable Long id){return questions.details(current.getCurrentUserId(),id).conversations();}
    @GetMapping("/commands/{id}") public Receipt receipt(@PathVariable UUID id){
        return questions.receipt(current.getCurrentUserId(),id).or(()->decisions.receipt(current.getCurrentUserId(),id)).orElseThrow(()->new PersonalQuestionFailure("COMMAND_NOT_OBSERVED"));
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Receipt create(@Valid @RequestBody Create c){
        return questions.execute(current.getCurrentUserId(),current.getCurrentIdentity().lifecycleEpoch(),new Command(c.commandId(),Action.CREATE,null,0,c.title(),c.problemStatement(),c.references(),c.conversationId()));
    }
    @PostMapping("/{id}/edit")
    public Receipt edit(@PathVariable Long id,@Valid @RequestBody Edit c){
        return questions.execute(current.getCurrentUserId(),current.getCurrentIdentity().lifecycleEpoch(),new Command(c.commandId(),Action.EDIT,id,c.expectedVersion(),c.title(),c.problemStatement(),c.references(),null));
    }
    @PostMapping("/{id}/{transition:resolve|reopen|archive}")
    public Receipt transition(@PathVariable Long id,@PathVariable String transition,@Valid @RequestBody Transition c){
        return questions.execute(current.getCurrentUserId(),current.getCurrentIdentity().lifecycleEpoch(),new Command(c.commandId(),Action.valueOf(transition.toUpperCase(Locale.ROOT)),id,c.expectedVersion(),null,null,List.of(),null));
    }
    @PostMapping("/{id}/conversations")
    public Receipt link(@PathVariable Long id,@Valid @RequestBody Link c){
        return questions.execute(current.getCurrentUserId(),current.getCurrentIdentity().lifecycleEpoch(),new Command(c.commandId(),Action.LINK_CONVERSATION,id,c.expectedVersion(),null,null,List.of(),c.conversationId()));
    }
    @PostMapping("/{id}/decisions") @ResponseStatus(HttpStatus.CREATED)
    public Receipt decide(@PathVariable Long id,@Valid @RequestBody Decide c){
        return decisions.execute(current.getCurrentUserId(),current.getCurrentIdentity().lifecycleEpoch(),new QuestionDecisionUseCase.Command(c.commandId(),id,c.expectedQuestionVersion(),
                c.expectedCurrentDecisionId(),c.actionKind(),c.actionText(),c.reason(),c.decisionDate(),c.references()));
    }
}

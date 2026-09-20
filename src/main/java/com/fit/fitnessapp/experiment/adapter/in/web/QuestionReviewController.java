package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase.*;
import com.fit.fitnessapp.experiment.query.QuestionReviewQuery;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;
@RestController @Profile("local") @RequestMapping("/web-api")
public class QuestionReviewController {
    private final CurrentUserApi current;private final QuestionReviewUseCase commands;private final QuestionReviewQuery query;private final PersonalQuestionUseCase questions;
    public QuestionReviewController(CurrentUserApi current,QuestionReviewUseCase commands,QuestionReviewQuery query,PersonalQuestionUseCase questions){this.current=current;this.commands=commands;this.query=query;this.questions=questions;}
    public record Schedule(@NotNull UUID commandId,@NotNull @Positive Long questionId,@NotNull @PositiveOrZero Long expectedQuestionVersion,Long decisionId,
        @NotNull LocalDate localDate,@NotNull LocalTime localTime,@NotBlank String timeZone,String utcOffset) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Move(@NotNull UUID commandId,@NotNull @Positive Long questionId,@NotNull @PositiveOrZero Long expectedQuestionVersion,@NotNull @PositiveOrZero Long expectedReviewVersion,
        @NotNull LocalDate localDate,@NotNull LocalTime localTime,@NotBlank String timeZone,String utcOffset) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    public record Finish(@NotNull UUID commandId,@NotNull @Positive Long questionId,@NotNull @PositiveOrZero Long expectedQuestionVersion,@NotNull @PositiveOrZero Long expectedReviewVersion,@Size(max=2000) String resultNote) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("Unknown field");}
    }
    @GetMapping("/reviews") public List<QuestionReviewQuery.View> scheduled(@RequestParam(defaultValue="50")int limit){return query.scheduled(current.getCurrentUserId(),limit);}
    @GetMapping("/questions/{id}/reviews") public List<QuestionReviewQuery.View> history(@PathVariable Long id){Long owner=current.getCurrentUserId();questions.details(owner,id);return query.history(owner,id);}
    @GetMapping("/reviews/{id}") public QuestionReviewQuery.View get(@PathVariable Long id){return query.find(current.getCurrentUserId(),id).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));}
    @GetMapping("/reviews/commands/{id}") public Receipt receipt(@PathVariable UUID id){return commands.receipt(current.getCurrentUserId(),id).orElseThrow(()->new PersonalQuestionFailure("COMMAND_NOT_OBSERVED"));}
    @GetMapping("/reviews/time-options") public Map<String,List<String>> timeOptions(@RequestParam LocalDate date,@RequestParam LocalTime time,@RequestParam String zone){
        current.getCurrentUserId();
        try{if(time.getSecond()!=0 || time.getNano()!=0)throw new DateTimeException("Minute precision required");return Map.of("offsets",ZoneId.of(zone).getRules().getValidOffsets(LocalDateTime.of(date,time)).stream().map(ZoneOffset::getId).toList());}
        catch(DateTimeException e){throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");}
    }
    @PostMapping("/reviews") @ResponseStatus(HttpStatus.CREATED) public Receipt schedule(@Valid @RequestBody Schedule c){
        var p=current.getCurrentIdentity();return commands.execute(p.userId(),p.lifecycleEpoch(),new Command(c.commandId(),Action.SCHEDULE,c.questionId(),c.expectedQuestionVersion(),null,null,c.decisionId(),c.localDate(),c.localTime(),c.timeZone(),c.utcOffset(),null));
    }
    @PostMapping("/reviews/{id}/reschedule") public Receipt move(@PathVariable Long id,@Valid @RequestBody Move c){
        var p=current.getCurrentIdentity();return commands.execute(p.userId(),p.lifecycleEpoch(),new Command(c.commandId(),Action.RESCHEDULE,c.questionId(),c.expectedQuestionVersion(),id,c.expectedReviewVersion(),null,c.localDate(),c.localTime(),c.timeZone(),c.utcOffset(),null));
    }
    @PostMapping("/reviews/{id}/{action:cancel|complete}") public Receipt finish(@PathVariable Long id,@PathVariable String action,@Valid @RequestBody Finish c){
        var p=current.getCurrentIdentity();return commands.execute(p.userId(),p.lifecycleEpoch(),new Command(c.commandId(),action.equals("cancel")?Action.CANCEL:Action.COMPLETE,c.questionId(),c.expectedQuestionVersion(),id,c.expectedReviewVersion(),null,null,null,null,null,c.resultNote()));
    }
}

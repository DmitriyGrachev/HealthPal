package com.fit.fitnessapp.knowledge.adapter.in.web;

import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.*;
import com.fit.fitnessapp.knowledge.application.service.PersonalFactQueryService;
import com.fit.fitnessapp.knowledge.domain.PersonalContextException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;

@RestController @Profile("local") @RequestMapping("/web-api")
public class PersonalFactController {
    private final CurrentUserApi current;private final PersonalContextCommandUseCase commands;private final PersonalFactQueryService facts;
    public PersonalFactController(CurrentUserApi current,PersonalContextCommandUseCase commands,PersonalFactQueryService facts) {this.current=current;this.commands=commands;this.facts=facts;}
    public record Change(@NotNull UUID commandId,Action action,UUID entryId,@PositiveOrZero Long expectedEntryVersion,
            UUID segmentId,UUID operationId,@Size(max=64) String key,@Size(max=2000) String value,
            LocalDate fromDate,LocalDate untilDateExclusive,LocalDate eventDate,@Size(max=64) String timeZone,Long legacyNoteId,String mode) {
        @JsonAnySetter public void unknown(String key,Object value) {throw new IllegalArgumentException("Unknown field");}
        Command command(Action operation,UUID target,UUID undo) {
            if(mode!=null && !mode.equals("APPEND") && !mode.equals("SPLIT")) throw new IllegalArgumentException("Invalid change mode");
            return new Command(commandId,operation,target,expectedEntryVersion==null?0:expectedEntryVersion,segmentId,undo,key,value,
                    eventDate==null?fromDate:eventDate,eventDate==null?untilDateExclusive:eventDate.plusDays(1),timeZone,legacyNoteId,"APPEND".equals(mode));
        }
    }
    @GetMapping("/facts") public List<PersonalFactQueryService.CatalogEntry> catalog() {return facts.catalog(current.getCurrentUserId());}
    @GetMapping("/facts/{id}") public PersonalFactQueryService.Details get(@PathVariable UUID id) {return facts.get(current.getCurrentUserId(),id);}
    @GetMapping("/facts/{id}/history") public PersonalFactQueryService.History history(@PathVariable UUID id,@RequestParam(required=false) Long cursor) {return facts.history(current.getCurrentUserId(),id,cursor);}
    @GetMapping("/facts/{id}/sources/{claim}") public PersonalFactQueryService.Source source(@PathVariable UUID id,@PathVariable Long claim) {return facts.source(current.getCurrentUserId(),id,claim);}
    @GetMapping("/fact-commands/{id}") public Receipt receipt(@PathVariable UUID id) {return commands.receipt(current.getCurrentUserId(),id).orElseThrow(()->new PersonalContextException("COMMAND_NOT_OBSERVED"));}
    @PostMapping("/facts") public Receipt create(@Valid @RequestBody Change c) {return commands.execute(current.getCurrentUserId(),c.command(Action.CREATE,null,null));}
    @PostMapping("/facts/{id}/changes") public Receipt change(@PathVariable UUID id,@Valid @RequestBody Change c) {return commands.execute(current.getCurrentUserId(),c.command(Action.CHANGE,id,null));}
    @PostMapping("/facts/{id}/corrections") public Receipt correct(@PathVariable UUID id,@Valid @RequestBody Change c) {return commands.execute(current.getCurrentUserId(),c.command(Action.CORRECT,id,null));}
    @PostMapping("/facts/{id}/retire") public Receipt retire(@PathVariable UUID id,@Valid @RequestBody Change c) {return commands.execute(current.getCurrentUserId(),c.command(Action.RETIRE,id,null));}
    @DeleteMapping("/facts/{id}") public Receipt forget(@PathVariable UUID id,@RequestHeader("X-Command-Id") UUID command,
            @RequestHeader("If-Match") String version) {
        long expected=Long.parseLong(version.replace("\"",""));
        return commands.execute(current.getCurrentUserId(),new Command(command,Action.FORGET,id,expected,null,null,null,null,null,null,null,null,false));
    }
    @PostMapping("/fact-operations/{id}/undo") public Receipt undo(@PathVariable UUID id,@Valid @RequestBody Change c) {
        var owner=current.getCurrentUserId();
        var previous=commands.receipt(owner,id).orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
        return commands.execute(owner,c.command(Action.UNDO,previous.entryId(),id));
    }
    @PostMapping("/fact-previews") public Preview preview(@Valid @RequestBody Change c) {
        return commands.preview(current.getCurrentUserId(),c.command(c.action(),c.entryId(),c.operationId()));
    }
}

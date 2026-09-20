package com.fit.fitnessapp.knowledge.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.knowledge.domain.PersonalFactDefinition;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController @Profile("local") @RequestMapping("/web-api")
public class PersonalContextController {
    private final CurrentUserApi current; private final PersonalContextQuery context;private final OwnerContextQuery owners;
    public PersonalContextController(CurrentUserApi current,PersonalContextQuery context,OwnerContextQuery owners) {this.current=current;this.context=context;this.owners=owners;}
    @GetMapping("/context") public PersonalContextSnapshot get(@RequestParam(required=false) LocalDate fromDate,@RequestParam(required=false) LocalDate toDate) {
        Long owner=current.getCurrentUserId();
        return context.assemble(fromDate==null && toDate==null?PersonalContextRequest.now(owner):PersonalContextRequest.period(owner,fromDate,toDate));
    }
    @GetMapping("/fact-definitions") public List<PersonalFactDefinition> definitions() {current.getCurrentUserId();return PersonalFactDefinition.ALL;}
    @GetMapping("/legacy-notes") public List<OwnerContextQuery.Note> notes(@RequestParam(required=false) Long cursor) {return owners.notes(current.getCurrentUserId(),cursor,30);}
}

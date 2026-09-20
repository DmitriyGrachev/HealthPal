package com.fit.fitnessapp.knowledge.application.service;

import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery;
import com.fit.fitnessapp.nutrition.query.LegacyProfileQuery;
import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.ObjectMapper;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class PersonalContextReader implements PersonalContextQuery {
    private final PersonalContextEntryRepositoryPort entries;
    private final OwnerContextQuery owners;
    private final PersonalGoalQuery goals;
    private final LegacyProfileQuery profiles;
    private final Clock clock;
    private final ObjectMapper json=new ObjectMapper();
    public PersonalContextReader(PersonalContextEntryRepositoryPort entries,OwnerContextQuery owners,PersonalGoalQuery goals,
            LegacyProfileQuery profiles,Clock clock) { this.entries=entries;this.owners=owners;this.goals=goals;this.profiles=profiles;this.clock=clock; }
    @Override @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public PersonalContextSnapshot assemble(PersonalContextRequest request) {
        var owner=owners.read(request.owner()); var zone=ZoneId.of(owner.timeZone()); var now=clock.instant();
        boolean point=request.scope()!=PersonalContextRequest.Scope.PERIOD;
        var at=request.scope()==PersonalContextRequest.Scope.AT?request.effectiveAt():now;
        var fromDate=point?at.atZone(zone).toLocalDate():request.fromDate();
        var toDate=point?fromDate:request.toDate();
        var from=point?at:fromDate.atStartOfDay(zone).toInstant();
        var until=point?at:toDate.plusDays(1).atStartOfDay(zone).toInstant();
        var eventFrom=fromDate.atStartOfDay(zone).toInstant();
        var eventUntil=toDate.plusDays(1).atStartOfDay(zone).toInstant();
        var facts=new ArrayList<PersonalFactView>();var constraints=new ArrayList<PersonalFactView>();
        var events=new ArrayList<PersonalFactView>();var planned=new ArrayList<PersonalFactView>();
        Instant next=null;
        var all=entries.all(request.owner());
        for(var entry:all) for(var segment:entry.segments()) {
            var view=view(entry,segment);
            boolean event=view.kind().equals("EVENT");
            boolean matches=event?segment.overlaps(eventFrom,eventUntil):point?segment.appliesAt(at):segment.overlaps(from,until);
            if(matches) {
                if(event) events.add(view);
                else if(view.key().startsWith("constraint.")) constraints.add(view);
                else facts.add(view);
            }
            if(segment.validFrom().isAfter(now)) {
                if(point && request.scope()==PersonalContextRequest.Scope.NOW && request.purpose()==ContextPurpose.PERSONAL_OVERVIEW) planned.add(view);
                next=min(next,segment.validFrom());
            }
            if(segment.validUntil()!=null && segment.validUntil().isAfter(now)) next=min(next,segment.validUntil());
        }
        Comparator<PersonalFactView> order=Comparator.comparing(PersonalFactView::validFrom).thenComparing(PersonalFactView::entryId);
        facts.sort(order);constraints.sort(order);events.sort(order);planned.sort(order);
        var goalHistory=goals.context(request.owner(),from,until,point);
        var profile=(request.purpose()==ContextPurpose.PERSONAL_OVERVIEW || request.includeLegacy())?profiles.read(request.owner()).orElse(null):null;
        var missing=new ArrayList<String>();
        if(facts.isEmpty() && constraints.isEmpty() && events.isEmpty()) missing.add("PERSONAL_CONTEXT_EMPTY");
        if(goalHistory.goals().isEmpty()) missing.add("PRIMARY_GOAL_NOT_SET");
        if(goalHistory.incomplete()) missing.add("HISTORICAL_GOALS_INCOMPLETE");
        int omitted=0;
        boolean ready=true;
        if(request.purpose()==ContextPurpose.PERSONAL_CHAT) {
            int budget=16000;
            for(var fact:constraints) budget-=fact.value().getBytes(StandardCharsets.UTF_8).length;
            if(budget<0) { ready=false;missing.add("REQUIRED_CONTEXT_TOO_LARGE"); }
            for(var list:List.of(facts,events)) {
                var it=list.iterator();
                while(it.hasNext()) { var item=it.next();int cost=item.value().getBytes(StandardCharsets.UTF_8).length;
                    if(cost>budget) { it.remove();omitted++; } else budget-=cost;
                }
            }
        }
        // Stable canonical refs and versions detect creates, deletes, period edits and changes of scope.
        var fingerprint=new LinkedHashMap<String,Object>();
        fingerprint.put("owner",request.owner());fingerprint.put("zone",owner.timeZone());fingerprint.put("policy",1);
        fingerprint.put("purpose",request.purpose());fingerprint.put("omitted",omitted);fingerprint.put("ready",ready);
        fingerprint.put("scope",request.scope());fingerprint.put("from",fromDate);fingerprint.put("to",toDate);
        if(request.scope()==PersonalContextRequest.Scope.AT) fingerprint.put("at",at);
        fingerprint.put("entries",all.stream().map(e->List.of(e.id(),e.version())).toList());
        fingerprint.put("facts",facts);fingerprint.put("constraints",constraints);fingerprint.put("events",events);
        fingerprint.put("planned",planned);fingerprint.put("goals",goalHistory);fingerprint.put("profile",profile);
        fingerprint.put("next",next);
        return new PersonalContextSnapshot(request.scope().name(),owner.timeZone(),now,fromDate,toDate,List.copyOf(facts),
                List.copyOf(constraints),List.copyOf(events),List.copyOf(planned),goalHistory.goals(),profile,List.copyOf(missing),
                hash(json.writeValueAsString(fingerprint)),1,next,omitted>0,omitted,ready);
    }
    public static PersonalFactView view(PersonalContextEntry e,PersonalEntrySegment s) {
        var definition=PersonalFactDefinition.of(e.key());
        return new PersonalFactView(e.id(),e.version(),e.key(),definition.label(),definition.kind().name(),s.id(),s.claimId(),
                s.sourceVersion(),s.value(),s.fromDate(),s.untilDateExclusive(),s.timeZone(),s.untilTimeZone(),
                s.validFrom(),s.validUntil(),s.recordedAt(),s.origin(),s.originNoteId(),"USER_CONTEXT","entry:"+e.id()+"/segment:"+s.id());
    }
    private static Instant min(Instant a,Instant b) { return a==null || b.isBefore(a)?b:a; }
    private String hash(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

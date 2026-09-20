package com.fit.fitnessapp.knowledge.application.service;

import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.knowledge.api.PersonalContextChangedEvent;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase;
import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort;
import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort.Operation;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class PersonalContextEntryService implements PersonalContextCommandUseCase {
    private final PersonalContextEntryRepositoryPort entries;
    private final OwnerContextQuery owners;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json=new ObjectMapper();
    public PersonalContextEntryService(PersonalContextEntryRepositoryPort entries, OwnerContextQuery owners,
            Clock clock, ApplicationEventPublisher events) {
        this.entries=entries;this.owners=owners;this.clock=clock;this.events=events;
    }
    @Override @Transactional
    public Receipt execute(Long owner,Command command) {
        if(owner==null || !entries.lockOwner(owner)) throw new PersonalContextException("OWNER_NOT_FOUND");
        var identity=owners.read(owner);
        var replay=entries.operation(owner,command.commandId());
        var fingerprint=hash(json.writeValueAsString(command));
        if(replay.isPresent()) {
            var previous=replay.get();
            if(previous.receipt().outcome().equals("FORGOTTEN")) return previous.receipt();
            if(!previous.fingerprint().equals(fingerprint)) throw new PersonalContextException("COMMAND_ID_REUSED");
            return previous.receipt();
        }
        var now=clock.instant().truncatedTo(ChronoUnit.MICROS);
        if(command.action()==Action.CREATE) return create(owner,command,identity.timeZone(),fingerprint,now);
        var entry=owned(owner,command.entryId());
        if(entry.version()!=command.expectedEntryVersion()) throw new PersonalContextException("VERSION_CONFLICT");
        var before=entry.segments();
        var after=desired(owner,entry,command,identity.timeZone(),now);
        if(command.action()!=Action.UNDO && command.action()!=Action.FORGET && same(before,after))
            throw new PersonalContextException("NOTHING_TO_CHANGE");
        var receipt=new Receipt(command.commandId(),command.commandId(),entry.id(),command.action().name(),
                command.action()==Action.FORGET?"FORGOTTEN":"APPLIED",entry.version(),entry.version()+1,
                ids(before),List.of(),now,command.action()!=Action.FORGET && command.action()!=Action.UNDO,
                earliest(before,after),latest(before,after));
        if(command.action()==Action.FORGET) {
            entries.forget(owner,entry.id(),new Operation(owner,fingerprint,receipt,null));
        } else {
            entries.save(owner,entry.id(),entry.version(),now,after);
            var persisted=owned(owner,entry.id());
            receipt=new Receipt(receipt.operationId(),receipt.commandId(),entry.id(),receipt.action(),"APPLIED",
                    entry.version(),persisted.version(),ids(before),ids(persisted.segments()),now,receipt.undoEligibleAtCommit(),
                    receipt.affectedFrom(),receipt.affectedUntil());
            entries.record(new Operation(owner,fingerprint,receipt,command.operationId()));
        }
        publish(owner,receipt);
        return entries.operation(owner,command.commandId()).orElseThrow().receipt();
    }
    private Receipt create(Long owner,Command c,String zone,String fingerprint,Instant now) {
        requireZone(c.timeZone(),zone);
        if(c.entryId()!=null || c.expectedEntryVersion()!=0) throw new PersonalContextException("INVALID_COMMAND");
        var definition=PersonalFactDefinition.of(c.key());
        if(!definition.multiple() && entries.all(owner).stream().anyMatch(e->e.key().equals(c.key())))
            throw new PersonalContextException("FACT_ALREADY_EXISTS");
        if(c.legacyNoteId()!=null && owners.note(owner,c.legacyNoteId()).isEmpty()) throw new PersonalContextException("NOTE_NOT_FOUND");
        UUID id=UUID.nameUUIDFromBytes(("entry:"+c.commandId()).getBytes(StandardCharsets.UTF_8));
        var segment=newSegment(c,now);
        validateEvent(definition,List.of(segment));
        entries.create(new PersonalContextEntry(id,owner,c.key(),1,now,now,List.of(segment)));
        var receipt=new Receipt(c.commandId(),c.commandId(),id,"CREATE","APPLIED",0,1,List.of(),
                ids(owned(owner,id).segments()),now,true,segment.validFrom(),segment.validUntil());
        entries.record(new Operation(owner,fingerprint,receipt,null));
        publish(owner,receipt);return entries.operation(owner,c.commandId()).orElseThrow().receipt();
    }
    @Override @Transactional(readOnly=true)
    public Optional<Receipt> receipt(Long owner,UUID command) {
        return entries.operation(owner,command).map(Operation::receipt);
    }
    @Override @Transactional(readOnly=true)
    public Preview preview(Long owner,Command c) {
        var zone=owners.read(owner).timeZone();
        var now=clock.instant();
        if(c.action()==Action.CREATE) {
            requireZone(c.timeZone(),zone);
            var segment=newSegment(c,now);
            validateEvent(PersonalFactDefinition.of(c.key()),List.of(segment));
            return new Preview(List.of(),List.of(period(segment)));
        }
        var entry=owned(owner,c.entryId());
        if(entry.version()!=c.expectedEntryVersion()) throw new PersonalContextException("VERSION_CONFLICT");
        return new Preview(entry.segments().stream().map(this::period).toList(),
                desired(owner,entry,c,zone,now).stream().map(this::period).toList());
    }
    public PersonalContextEntry owned(Long owner,UUID id) {
        if(id==null) throw new PersonalContextException("FACT_NOT_FOUND");
        return entries.find(owner,id).orElseThrow(()->new PersonalContextException(
                entries.forgotten(owner,id)?"FACT_FORGOTTEN":"FACT_NOT_FOUND"));
    }
    private List<PersonalEntrySegment> desired(Long owner,PersonalContextEntry entry,Command c,String zone,Instant now) {
        if(c.legacyNoteId()!=null) throw new PersonalContextException("INVALID_COMMAND");
        var definition=PersonalFactDefinition.of(entry.key());
        if(c.action()!=Action.UNDO && c.action()!=Action.FORGET) requireZone(c.timeZone(),zone);
        if(definition.kind()==PersonalFactDefinition.Kind.EVENT && (c.action()==Action.CHANGE || c.action()==Action.RETIRE))
            throw new PersonalContextException("INVALID_EVENT_OPERATION");
        var result=switch(c.action()) {
            case CHANGE -> c.append() ? PersonalTimelinePlanner.append(entry.segments(),newSegment(c,now))
                    : PersonalTimelinePlanner.split(entry.segments(),c.segmentId(),c.fromDate(),c.value(),c.timeZone(),segmentId(c));
            case CORRECT -> PersonalTimelinePlanner.correct(entry.segments(),c.segmentId(),c.value(),c.fromDate(),c.untilDateExclusive(),c.timeZone());
            case RETIRE -> PersonalTimelinePlanner.retire(entry.segments(),c.fromDate(),c.timeZone());
            case FORGET -> List.<PersonalEntrySegment>of();
            case UNDO -> undo(owner,entry,c);
            case CREATE -> throw new PersonalContextException("INVALID_COMMAND");
        };
        validateEvent(definition,result);
        return PersonalTimelinePlanner.validate(result);
    }
    private List<PersonalEntrySegment> undo(Long owner,PersonalContextEntry entry,Command c) {
        if(c.operationId()==null) throw new PersonalContextException("UNDO_CONFLICT");
        var operation=entries.operation(owner,c.operationId()).orElseThrow(()->new PersonalContextException("UNDO_CONFLICT"));
        var receipt=operation.receipt();
        if(!receipt.entryId().equals(entry.id()) || !receipt.undoEligibleAtCommit() || receipt.afterVersion()!=entry.version())
            throw new PersonalContextException("UNDO_CONFLICT");
        var ids=new HashSet<>(receipt.beforeClaims());
        var desired=entries.revisions(owner,entry.id()).stream().filter(s->ids.contains(s.claimId())).toList();
        if(desired.size()!=ids.size()) throw new PersonalContextException("UNDO_CONFLICT");
        return desired;
    }
    private PersonalEntrySegment newSegment(Command c,Instant now) {
        return new PersonalEntrySegment(segmentId(c),null,0,c.value(),c.fromDate(),c.untilDateExclusive(),c.timeZone(),
                c.legacyNoteId()==null?"MANUAL":"LEGACY_NOTE",c.legacyNoteId(),now);
    }
    private UUID segmentId(Command c) { return UUID.nameUUIDFromBytes(("segment:"+c.commandId()).getBytes(StandardCharsets.UTF_8)); }
    private void validateEvent(PersonalFactDefinition definition,List<PersonalEntrySegment> segments) {
        if(definition.kind()==PersonalFactDefinition.Kind.EVENT && (segments.size()>1 || segments.stream().anyMatch(s->
                !s.fromDate().plusDays(1).equals(s.untilDateExclusive())))) throw new PersonalContextException("INVALID_EVENT_PERIOD");
    }
    private void requireZone(String requested,String current) {
        if(!Objects.equals(requested,current)) throw new PersonalContextException("TIME_ZONE_CHANGED");
    }
    private List<Long> ids(List<PersonalEntrySegment> segments) { return segments.stream().map(PersonalEntrySegment::claimId).toList(); }
    private Period period(PersonalEntrySegment s) { return new Period(s.id(),s.value(),s.fromDate(),s.untilDateExclusive(),
            s.timeZone(),s.untilTimeZone(),s.validFrom(),s.validUntil()); }
    private boolean same(List<PersonalEntrySegment> before,List<PersonalEntrySegment> after) {
        return before.stream().map(this::period).toList().equals(after.stream().map(this::period).toList());
    }
    private Instant earliest(List<PersonalEntrySegment> a,List<PersonalEntrySegment>b) {
        return java.util.stream.Stream.concat(a.stream(),b.stream()).map(PersonalEntrySegment::validFrom).min(Comparator.naturalOrder()).orElse(null);
    }
    private Instant latest(List<PersonalEntrySegment>a,List<PersonalEntrySegment>b) {
        var combined=java.util.stream.Stream.concat(a.stream(),b.stream()).toList();
        return combined.stream().anyMatch(s->s.validUntil()==null)?null:
                combined.stream().map(PersonalEntrySegment::validUntil).max(Comparator.naturalOrder()).orElse(null);
    }
    private void publish(Long owner,Receipt r) { events.publishEvent(new PersonalContextChangedEvent(owner,r.entryId(),r.operationId(),
            r.action(),r.beforeVersion(),r.afterVersion(),r.affectedFrom(),r.affectedUntil(),r.committedAt())); }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

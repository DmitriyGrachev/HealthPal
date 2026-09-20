package com.fit.fitnessapp.knowledge.application.service;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Receipt;
import com.fit.fitnessapp.knowledge.context.PersonalFactView;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service @Transactional(readOnly=true)
public class PersonalFactQueryService implements com.fit.fitnessapp.knowledge.context.PersonalFactQuery {
    private final PersonalContextEntryRepositoryPort entries;
    private final OwnerContextQuery owners;
    public PersonalFactQueryService(PersonalContextEntryRepositoryPort entries,OwnerContextQuery owners) {this.entries=entries;this.owners=owners;}
    public record Details(UUID id,String key,String label,long version,List<PersonalFactView> segments,Receipt latestOperation) {}
    public record History(List<Receipt> operations,List<PersonalFactView> revisions,Long nextCursor) {}
    public record Source(PersonalFactView fact,OwnerContextQuery.Note originalNote,String noteState) {}
    public record CatalogEntry(PersonalFactView fact,boolean empty) {}
    public Target target(Long owner,UUID id) {
        var entry=owned(owner,id);
        return new Target(entry.id(),entry.key(),entry.version(),entry.segments().stream().map(s->PersonalContextReader.view(entry,s)).toList());
    }
    public List<CatalogEntry> catalog(Long owner) {
        return entries.all(owner).stream().map(e -> {
            var segments=e.segments().isEmpty()?entries.revisions(owner,e.id()):e.segments();
            return new CatalogEntry(PersonalContextReader.view(e,segments.getLast()),e.segments().isEmpty());
        }).toList();
    }
    public Details get(Long owner,UUID id) {
        var e=owned(owner,id);var last=entries.history(owner,id,Long.MAX_VALUE,1);
        return new Details(id,e.key(),PersonalFactDefinition.of(e.key()).label(),e.version(),
                e.segments().stream().map(s->PersonalContextReader.view(e,s)).toList(),last.isEmpty()?null:last.getFirst().receipt());
    }
    public History history(Long owner,UUID id,Long cursor) {
        var e=owned(owner,id);var ops=entries.history(owner,id,cursor==null?Long.MAX_VALUE:cursor,50);
        var ids=new HashSet<Long>(); ops.forEach(o->{ids.addAll(o.receipt().beforeClaims());ids.addAll(o.receipt().afterClaims());});
        return new History(ops.stream().map(PersonalContextEntryRepositoryPort.Operation::receipt).toList(),
                entries.revisions(owner,id).stream().filter(s->ids.contains(s.claimId())).map(s->PersonalContextReader.view(e,s)).toList(),
                ops.size()==50?ops.getLast().receipt().afterVersion():null);
    }
    public Source source(Long owner,UUID id,Long claim) {
        var e=owned(owner,id);
        var s=entries.revisions(owner,id).stream().filter(v->v.claimId().equals(claim)).findFirst()
                .orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
        var note=s.originNoteId()==null?null:owners.note(owner,s.originNoteId()).orElse(null);
        return new Source(PersonalContextReader.view(e,s),note,s.originNoteId()==null?"MANUAL":note==null?"DELETED":"AVAILABLE");
    }
    private PersonalContextEntry owned(Long owner,UUID id) {
        return entries.find(owner,id).orElseThrow(()->new PersonalContextException(entries.forgotten(owner,id)?"FACT_FORGOTTEN":"FACT_NOT_FOUND"));
    }
}

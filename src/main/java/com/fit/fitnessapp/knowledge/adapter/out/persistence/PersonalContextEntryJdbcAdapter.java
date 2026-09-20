package com.fit.fitnessapp.knowledge.adapter.out.persistence;

import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Receipt;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;
import java.sql.*;
import java.time.*;
import java.util.*;

@Repository
public class PersonalContextEntryJdbcAdapter implements PersonalContextEntryRepositoryPort {
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final ObjectMapper json = new ObjectMapper();
    public PersonalContextEntryJdbcAdapter(JdbcTemplate jdbc) { this.jdbc=jdbc; this.named=new NamedParameterJdbcTemplate(jdbc); }
    public boolean lockOwner(Long owner) {
        return !jdbc.query("SELECT id FROM users WHERE id=? FOR UPDATE",(rs,n)->rs.getLong(1),owner).isEmpty();
    }
    public Optional<PersonalContextEntry> find(Long owner, UUID id) {
        return jdbc.query("SELECT * FROM knowledge_personal_entries WHERE user_id=? AND id=?",
                (rs,n)->entry(rs,List.of()),owner,id).stream().findFirst().map(e -> withSegments(e, heads(owner,id)));
    }
    public List<PersonalContextEntry> all(Long owner) {
        var segments=jdbc.query("SELECT * FROM knowledge_claims WHERE user_id=? AND personal_entry_id IS NOT NULL AND temporal_status='ACTIVE' ORDER BY valid_from,id",
                (rs,n)->Map.entry(rs.getObject("personal_entry_id",UUID.class),segment(rs)),owner);
        var grouped=new HashMap<UUID,List<PersonalEntrySegment>>();
        segments.forEach(pair->grouped.computeIfAbsent(pair.getKey(),ignored->new ArrayList<>()).add(pair.getValue()));
        return jdbc.query("SELECT * FROM knowledge_personal_entries WHERE user_id=? ORDER BY entry_key,id",
                (rs,n)->entry(rs,grouped.getOrDefault(rs.getObject("id",UUID.class),List.of())),owner);
    }
    public void create(PersonalContextEntry entry) {
        jdbc.update("""
                INSERT INTO knowledge_personal_entries(id,user_id,entry_key,kind,aggregate_version,created_at,updated_at)
                VALUES(?,?,?,?,1,?,?)
                """,entry.id(),entry.userId(),entry.key(),PersonalFactDefinition.of(entry.key()).kind().name(),
                ts(entry.createdAt()),ts(entry.updatedAt()));
        for(var segment:entry.segments()) insertRevision(entry.userId(),entry.id(),entry.key(),segment,entry.createdAt());
    }
    public void save(Long owner, UUID id, long expectedVersion, Instant now, List<PersonalEntrySegment> desired) {
        var current=find(owner,id).orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
        if(jdbc.update("UPDATE knowledge_personal_entries SET aggregate_version=aggregate_version+1,updated_at=? WHERE user_id=? AND id=? AND aggregate_version=?",
                ts(now),owner,id,expectedVersion)!=1) throw new PersonalContextException("VERSION_CONFLICT");
        var next=new HashMap<UUID,PersonalEntrySegment>(); desired.forEach(s->next.put(s.id(),s));
        var changed=new HashSet<UUID>();
        for(var old:current.segments()) {
            var replacement=next.get(old.id());
            if(replacement==null || !equivalent(old,replacement)) {
                jdbc.update("UPDATE knowledge_claims SET temporal_status='SUPERSEDED',aggregate_version=aggregate_version+1,updated_at=? WHERE user_id=? AND id=? AND temporal_status='ACTIVE'",
                        ts(now),owner,old.claimId());
                changed.add(old.id());
            }
        }
        var existing=new HashSet<UUID>(); current.segments().forEach(s->existing.add(s.id()));
        for(var segment:desired) if(!existing.contains(segment.id()) || changed.contains(segment.id()))
            insertRevision(owner,id,current.key(),segment,now);
    }
    public List<PersonalEntrySegment> revisions(Long owner, UUID id) {
        return jdbc.query("SELECT * FROM knowledge_claims WHERE user_id=? AND personal_entry_id=? ORDER BY id",
                (rs,n)->segment(rs),owner,id);
    }
    public Optional<Operation> operation(Long owner, UUID command) {
        var result=jdbc.query("SELECT * FROM knowledge_personal_entry_operations WHERE user_id=? AND command_id=?",
                (rs,n)->operation(rs),owner,command).stream().findFirst();
        if(result.isPresent()) return result;
        return jdbc.query("SELECT entry_id,deleted_at FROM knowledge_personal_deletions WHERE user_id=? AND command_id=?",
                (rs,n)->new Operation(owner,null,new Receipt(command,command,rs.getObject(1,UUID.class),"FORGET","FORGOTTEN",
                        0,0,List.of(),List.of(),rs.getTimestamp(2).toInstant(),false,null,null),null),owner,command).stream().findFirst();
    }
    public List<Operation> history(Long owner, UUID id, long beforeVersion, int limit) {
        return jdbc.query("SELECT * FROM knowledge_personal_entry_operations WHERE user_id=? AND entry_id=? AND after_version<? ORDER BY after_version DESC LIMIT ?",
                (rs,n)->operation(rs),owner,id,beforeVersion,Math.max(1,Math.min(50,limit)));
    }
    public void record(Operation op) {
        var r=op.receipt();
        jdbc.update("""
                INSERT INTO knowledge_personal_entry_operations(user_id,command_id,entry_id,request_fingerprint,action,
                    before_version,after_version,before_claims,after_claims,committed_at,compensates,affected_from,affected_until)
                VALUES(?,?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?)
                """,op.owner(),r.commandId(),r.entryId(),op.fingerprint(),r.action(),r.beforeVersion(),r.afterVersion(),
                json.writeValueAsString(r.beforeClaims()),json.writeValueAsString(r.afterClaims()),ts(r.committedAt()),
                op.compensates(),ts(r.affectedFrom()),ts(r.affectedUntil()));
    }
    public boolean forgotten(Long owner, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM knowledge_personal_deletions WHERE user_id=? AND entry_id=?)",
                Boolean.class,owner,id));
    }
    public void forget(Long owner, UUID id, Operation deletion) {
        jdbc.update("""
                INSERT INTO knowledge_personal_deletions(user_id,command_id,entry_id,deleted_at)
                SELECT user_id,command_id,entry_id,? FROM knowledge_personal_entry_operations WHERE user_id=? AND entry_id=?
                ON CONFLICT DO NOTHING
                """,ts(deletion.receipt().committedAt()),owner,id);
        jdbc.update("INSERT INTO knowledge_personal_deletions(user_id,command_id,entry_id,deleted_at) VALUES(?,?,?,?)",
                owner,deletion.receipt().commandId(),id,ts(deletion.receipt().committedAt()));
        // Remove all source receipts before the claim cascade; receipts must not retain old source/plaintext metadata.
        jdbc.update("""
                DELETE FROM knowledge_claim_command_receipts r USING knowledge_claims c
                WHERE c.user_id=? AND c.personal_entry_id=? AND r.user_id=c.user_id
                AND r.source_type=c.source_type AND r.source_id=c.source_id
                """,owner,id);
        jdbc.update("DELETE FROM knowledge_personal_entries WHERE user_id=? AND id=?",owner,id);
    }
    private List<PersonalEntrySegment> heads(Long owner, UUID id) {
        return jdbc.query("SELECT * FROM knowledge_claims WHERE user_id=? AND personal_entry_id=? AND temporal_status='ACTIVE' ORDER BY valid_from,id",
                (rs,n)->segment(rs),owner,id);
    }
    private void insertRevision(Long owner, UUID entryId, String key, PersonalEntrySegment s, Instant now) {
        var previous=jdbc.query("SELECT id,source_version FROM knowledge_claims WHERE user_id=? AND personal_entry_id=? AND personal_segment_id=? ORDER BY source_version DESC LIMIT 1",
                (rs,n)->new long[]{rs.getLong(1),rs.getLong(2)},owner,entryId,s.id());
        Long previousId=previous.isEmpty()?null:previous.getFirst()[0];
        long revision=previous.isEmpty()?1:previous.getFirst()[1]+1;
        var source=new ClaimSourceRef("USER_CONTEXT","entry:"+entryId+"/segment:"+s.id(),revision);
        var claim=KnowledgeClaim.create(owner,new ClaimSubject("owner:"+owner),new ClaimPredicate(key),
                TypedClaimValue.text(s.value()),ClaimOrigin.USER_DECLARED,ClaimVerification.SUPPORTED,source,now,
                s.validFrom(),s.validUntil(),new ClaimConfidenceBasis(ClaimConfidenceBasis.Type.USER_CONFIRMATION,"1"),List.of(),now);
        var params=new MapSqlParameterSource()
                .addValue("owner",owner).addValue("subject",claim.subject().value()).addValue("subjectNorm",claim.subject().normalized())
                .addValue("key",key).addValue("value",claim.value().canonicalValue()).addValue("source",source.sourceId())
                .addValue("revision",revision).addValue("now",ts(now)).addValue("from",ts(s.validFrom())).addValue("until",ts(s.validUntil()))
                .addValue("hash",claim.contentHash()).addValue("previous",previousId).addValue("entry",entryId).addValue("segment",s.id())
                .addValue("fromDate",s.fromDate()).addValue("untilDate",s.untilDateExclusive()).addValue("zone",s.timeZone())
                .addValue("untilZone",s.untilTimeZone()).addValue("origin",s.origin()).addValue("note",s.originNoteId());
        named.update("""
                INSERT INTO knowledge_claims(user_id,subject,subject_normalized,predicate,predicate_normalized,value,value_type,
                    origin,verification,temporal_status,confidence_basis,confidence_score,source_type,source_id,source_version,
                    observed_at,valid_from,valid_until,content_hash,schema_version,supersedes_claim_id,aggregate_version,created_at,updated_at,
                    personal_entry_id,personal_segment_id,personal_from_date,personal_until_date,personal_time_zone,personal_until_time_zone,
                    personal_origin,personal_note_id)
                VALUES(:owner,:subject,:subjectNorm,:key,:key,jsonb_build_object('value',CAST(:value AS text)),'TEXT',
                    'USER_DECLARED','SUPPORTED','ACTIVE','USER_CONFIRMATION',1,'USER_CONTEXT',:source,:revision,
                    :now,:from,:until,:hash,1,:previous,0,:now,:now,:entry,:segment,:fromDate,:untilDate,:zone,:untilZone,:origin,:note)
                """,params);
    }
    private boolean equivalent(PersonalEntrySegment a, PersonalEntrySegment b) {
        return a.value().equals(b.value()) && a.validFrom().equals(b.validFrom()) && Objects.equals(a.validUntil(),b.validUntil())
                && a.timeZone().equals(b.timeZone()) && a.untilTimeZone().equals(b.untilTimeZone())
                && a.origin().equals(b.origin()) && Objects.equals(a.originNoteId(),b.originNoteId());
    }
    private Operation operation(ResultSet rs) throws SQLException {
        UUID command=rs.getObject("command_id",UUID.class);
        String action=rs.getString("action");
        return new Operation(rs.getLong("user_id"),rs.getString("request_fingerprint"),
                new Receipt(command,command,rs.getObject("entry_id",UUID.class),action,"APPLIED",
                        rs.getLong("before_version"),rs.getLong("after_version"),
                        List.of(json.readValue(rs.getString("before_claims"),Long[].class)),
                        List.of(json.readValue(rs.getString("after_claims"),Long[].class)),rs.getTimestamp("committed_at").toInstant(),
                        !action.equals("UNDO"),instant(rs,"affected_from"),instant(rs,"affected_until")),rs.getObject("compensates",UUID.class));
    }
    private PersonalContextEntry entry(ResultSet rs,List<PersonalEntrySegment> segments) throws SQLException {
        return new PersonalContextEntry(rs.getObject("id",UUID.class),rs.getLong("user_id"),rs.getString("entry_key"),
                rs.getLong("aggregate_version"),rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant(),segments);
    }
    private PersonalContextEntry withSegments(PersonalContextEntry e,List<PersonalEntrySegment> segments) {
        return new PersonalContextEntry(e.id(),e.userId(),e.key(),e.version(),e.createdAt(),e.updatedAt(),segments);
    }
    private PersonalEntrySegment segment(ResultSet rs) throws SQLException {
        String text=json.readTree(rs.getString("value")).get("value").asString();
        return new PersonalEntrySegment(rs.getObject("personal_segment_id",UUID.class),rs.getLong("id"),rs.getLong("source_version"),text,
                rs.getObject("personal_from_date",LocalDate.class),rs.getObject("personal_until_date",LocalDate.class),
                rs.getString("personal_time_zone"),rs.getString("personal_origin"),rs.getObject("personal_note_id",Long.class),
                rs.getTimestamp("created_at").toInstant(),rs.getString("personal_until_time_zone"));
    }
    private static Timestamp ts(Instant i) { return i==null?null:Timestamp.from(i); }
    private static Instant instant(ResultSet r,String column)throws SQLException { var t=r.getTimestamp(column);return t==null?null:t.toInstant(); }
}

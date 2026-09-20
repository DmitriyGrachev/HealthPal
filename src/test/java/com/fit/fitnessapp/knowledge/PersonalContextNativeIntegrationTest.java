package com.fit.fitnessapp.knowledge;

import com.fit.fitnessapp.auth.adapter.out.persistence.OwnerContextJdbcAdapter;
import com.fit.fitnessapp.knowledge.adapter.out.persistence.*;
import com.fit.fitnessapp.knowledge.application.service.PersonalContextEntryService;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.*;
import com.fit.fitnessapp.knowledge.domain.PersonalContextException;
import com.fit.fitnessapp.support.NativePersonalTestDatabase;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL", matches=".+")
class PersonalContextNativeIntegrationTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;
    static com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase service;
    static PersonalContextEntryJdbcAdapter entries;
    static final java.util.concurrent.atomic.AtomicReference<Instant> testNow = new java.util.concurrent.atomic.AtomicReference<>();
    Long owner;
    @Configuration @EnableTransactionManagement static class Transactions {}
    @BeforeAll static void start() throws Exception {
        var ds = NativePersonalTestDatabase.prepare();
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> ds);
        context.registerBean(JdbcTemplate.class, () -> new JdbcTemplate(ds));
        context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(ds));
        context.registerBean(Clock.class, () -> new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return Clock.fixed(testNow.get(),zone); }
            public Instant instant() { return testNow.get(); }
        });
        context.register(Transactions.class, OwnerContextJdbcAdapter.class, PersonalContextEntryJdbcAdapter.class,
                KnowledgeClaimJdbcRepositoryAdapter.class, PersonalContextEntryService.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalContextReader.class,
                com.fit.fitnessapp.experiment.adapter.out.persistence.PersonalGoalJdbcAdapter.class,
                com.fit.fitnessapp.nutrition.adapter.out.persistence.LegacyProfileJdbcAdapter.class);
        context.refresh();
        jdbc = context.getBean(JdbcTemplate.class); service = context.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class);
        entries = context.getBean(PersonalContextEntryJdbcAdapter.class);
    }
    @BeforeEach void owner() {
        testNow.set(Instant.parse("2026-09-08T09:00:00Z"));
        String name = "personal-" + UUID.randomUUID();
        owner = jdbc.queryForObject("INSERT INTO users(username,email,password,time_zone) VALUES(?,?,'test','Europe/Chisinau') RETURNING id",
                Long.class, name, name+"@example.test");
    }
    @AfterEach void deleteOwner() { jdbc.update("DELETE FROM users WHERE id=?", owner); }
    @AfterAll static void stop() { if (context != null) context.close(); }
    Command create() { return new Command(UUID.randomUUID(), Action.CREATE, null, 0, null, null, "schedule.training",
            "Вечером", LocalDate.parse("2020-09-01"), null, "Europe/Chisinau", null, false); }
    Command correction(Receipt receipt, String value) {
        var segment = entries.find(owner, receipt.entryId()).orElseThrow().segments().getFirst();
        return new Command(UUID.randomUUID(), Action.CORRECT, receipt.entryId(), receipt.afterVersion(), segment.id(), null,
                null, value, segment.fromDate(), null, "Europe/Chisinau", null, false);
    }
    @Test void concurrentCorrectionsReplayAndGuardedUndoPreserveTheTimeline() throws Exception {
        var create = create(); var first = service.execute(owner, create);
        var left = correction(first, "Утром"); var right = correction(first, "Днём");
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var futures = List.of(left,right).stream().map(c -> pool.submit(() -> {
                start.await(); try { return service.execute(owner,c); }
                catch (PersonalContextException e) { assertThat(e.code()).isEqualTo("VERSION_CONFLICT"); return null; }
            })).toList();
            start.countDown();
            var results = new ArrayList<Receipt>();
            for (var f : futures) { var result=f.get(10,TimeUnit.SECONDS); if(result!=null) results.add(result); }
            assertThat(results).hasSize(1);
            var second = results.getFirst();
            assertThat(service.execute(owner, create)).isEqualTo(first);
            var undo = service.execute(owner, new Command(UUID.randomUUID(),Action.UNDO,first.entryId(),2,null,
                    second.operationId(),null,null,null,null,null,null,false));
            assertThat(undo.afterVersion()).isEqualTo(3);
            assertThat(entries.find(owner,first.entryId()).orElseThrow().segments())
                    .extracting(s -> s.value()).containsExactly("Вечером");
            assertThatThrownBy(() -> service.execute(owner,new Command(UUID.randomUUID(),Action.UNDO,first.entryId(),3,null,
                    first.operationId(),null,null,null,null,null,null,false)))
                    .isInstanceOf(PersonalContextException.class).hasMessageContaining("UNDO_CONFLICT");
        }
    }
    @Test void forgettingErasesRevisionsAndProjectionAndFencesOldRequests() {
        var command=create(); var receipt=service.execute(owner,command);
        var lifecycle=new KnowledgeUserDataLifecycleParticipant(jdbc);
        assertThat((List<?>)lifecycle.exportData(owner).values().get("personalEntries")).hasSize(1);
        jdbc.update("INSERT INTO memory_projection_generations(id,user_id,status,schema_version) VALUES(?,?,'ACTIVE',1)",UUID.randomUUID(),owner);
        jdbc.update("""
            INSERT INTO user_memory(content,metadata)
            SELECT 'private copy', jsonb_build_object('user_id',c.user_id,'projection_kind','KNOWLEDGE_CLAIM',
                'projection_generation',g.id,'claim_id',c.id,'source_type',c.source_type,'source_id',c.source_id,
                'source_version',c.source_version,'aggregate_version',c.aggregate_version,'content_hash',c.content_hash,
                'projection_schema',1,'memory_type','SEMANTIC','claim_origin',c.origin,'claim_verification',c.verification)
            FROM knowledge_claims c JOIN memory_projection_generations g ON g.user_id=c.user_id WHERE c.user_id=?
            """,owner);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_memory WHERE user_id=?",Long.class,owner)).isEqualTo(1);
        service.execute(owner,new Command(UUID.randomUUID(),Action.FORGET,receipt.entryId(),1,null,null,null,null,null,null,null,null,false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_claims WHERE user_id=?",Long.class,owner)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_memory WHERE user_id=?",Long.class,owner)).isZero();
        assertThat(service.execute(owner,command).outcome()).isEqualTo("FORGOTTEN");
        assertThat(service.receipt(owner,command.commandId()).orElseThrow().beforeClaims()).isEmpty();
        assertThat(service.receipt(owner+100000,command.commandId())).isEmpty();
        lifecycle.deleteData(owner);
        assertThat(service.receipt(owner,command.commandId())).isEmpty();
        assertThat(lifecycle.exportData(owner).values().values()).allSatisfy(rows->assertThat((List<?>)rows).isEmpty());
    }
    @Test void contextUsesCorrectedPastAndKeepsFutureSeparateWithoutProjection() {
        var query=context.getBean(com.fit.fitnessapp.knowledge.context.PersonalContextQuery.class);
        var first=service.execute(owner,create());
        var segment=entries.find(owner,first.entryId()).orElseThrow().segments().getFirst();
        service.execute(owner,new Command(UUID.randomUUID(),Action.CHANGE,first.entryId(),1,segment.id(),null,null,"Утром",
                LocalDate.parse("2026-09-14"),null,"Europe/Chisinau",null,false));
        service.execute(owner,new Command(UUID.randomUUID(),Action.CORRECT,first.entryId(),2,segment.id(),null,null,"Днём",
                LocalDate.parse("2020-09-01"),LocalDate.parse("2026-09-14"),"Europe/Chisinau",null,false));
        var now=query.assemble(com.fit.fitnessapp.knowledge.context.PersonalContextRequest.now(owner));
        assertThat(now.facts()).extracting(f->f.value()).containsExactly("Днём");
        assertThat(now.plannedChanges()).extracting(f->f.value()).containsExactly("Утром");
        assertThat(now.nextValidityBoundary()).isEqualTo(Instant.parse("2026-09-13T21:00:00Z"));
        var past=query.assemble(com.fit.fitnessapp.knowledge.context.PersonalContextRequest.period(owner,
                LocalDate.parse("2026-09-03"),LocalDate.parse("2026-09-03")));
        assertThat(past.facts()).extracting(f->f.value()).containsExactly("Днём");
        var future=query.assemble(com.fit.fitnessapp.knowledge.context.PersonalContextRequest.period(owner,
                LocalDate.parse("2026-09-14"),LocalDate.parse("2026-09-14")));
        assertThat(future.facts()).extracting(f->f.value()).containsExactly("Утром");
        assertThat(future.snapshotVersion()).isNotEqualTo(now.snapshotVersion());
        assertThat(now.missingness()).doesNotContain("NARRATIVE_PROJECTION");
        testNow.set(now.nextValidityBoundary());
        var afterBoundary=query.assemble(com.fit.fitnessapp.knowledge.context.PersonalContextRequest.now(owner));
        assertThat(afterBoundary.facts()).extracting(f->f.value()).containsExactly("Утром");
        assertThat(afterBoundary.snapshotVersion()).isNotEqualTo(now.snapshotVersion());
        assertThat(afterBoundary.plannedChanges()).isEmpty();
    }
}

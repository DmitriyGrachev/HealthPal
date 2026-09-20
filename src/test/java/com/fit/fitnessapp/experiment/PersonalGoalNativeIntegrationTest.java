package com.fit.fitnessapp.experiment;

import com.fit.fitnessapp.auth.adapter.out.persistence.OwnerContextJdbcAdapter;
import com.fit.fitnessapp.experiment.adapter.out.persistence.*;
import com.fit.fitnessapp.experiment.application.service.PersonalGoalService;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.*;
import com.fit.fitnessapp.support.NativePersonalTestDatabase;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class PersonalGoalNativeIntegrationTest {
    @Configuration @EnableTransactionManagement static class Transactions {}
    @Test void replacementRollbackReplayAndCompensationKeepOnePrimaryGoal() throws Exception {
        var ds=NativePersonalTestDatabase.prepare(); var jdbc=new JdbcTemplate(ds);
        try(var context=new AnnotationConfigApplicationContext()) {
            context.registerBean(DataSource.class,()->ds);
            context.registerBean(JdbcTemplate.class,()->jdbc);
            context.registerBean(DataSourceTransactionManager.class,()->new DataSourceTransactionManager(ds));
            context.registerBean(Clock.class,()->Clock.systemUTC());
            context.register(Transactions.class,OwnerContextJdbcAdapter.class,ExperimentJdbcRepositoryAdapter.class,
                    PersonalGoalJdbcAdapter.class,PersonalGoalService.class); context.refresh();
            var service=context.getBean(com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.class);
            String name="goal-"+UUID.randomUUID();
            Long owner=jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,'test') RETURNING id",
                    Long.class,name,name+"@example.test");
            try {
                var firstCommand=new Command(UUID.randomUUID(),Action.CHOOSE,null,0,null,
                        new Parameters("Двигаться регулярно","HABIT","FREQUENCY",3.0,null,"раз/неделю",null),null);
                var first=service.execute(owner,firstCommand);
                jdbc.execute("""
                    CREATE OR REPLACE FUNCTION fail_personal_goal_test() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN IF NEW.name='FAIL_WRITE' THEN RAISE EXCEPTION 'injected second-write failure'; END IF; RETURN NEW; END $$;
                    CREATE TRIGGER fail_personal_goal_test BEFORE INSERT ON goals FOR EACH ROW EXECUTE FUNCTION fail_personal_goal_test()
                    """);
                try {
                    assertThatThrownBy(()->service.execute(owner,new Command(UUID.randomUUID(),Action.REPLACE,first.goalId(),
                            first.afterVersion(),null,new Parameters("FAIL_WRITE","CUSTOM","CUSTOM",null,null,null,null),null)))
                            .isInstanceOf(RuntimeException.class);
                } finally { jdbc.execute("DROP TRIGGER fail_personal_goal_test ON goals; DROP FUNCTION fail_personal_goal_test()"); }
                assertThat(jdbc.queryForObject("SELECT status FROM goals WHERE id=?",String.class,first.goalId())).isEqualTo("ACTIVE");
                var replacement=service.execute(owner,new Command(UUID.randomUUID(),Action.REPLACE,first.goalId(),first.afterVersion(),
                        null,new Parameters("Силовые тренировки","PERFORMANCE","STRENGTH",null,null,null,null),null));
                assertThat(service.execute(owner,firstCommand)).isEqualTo(first);
                var undo=service.execute(owner,new Command(UUID.randomUUID(),Action.UNDO,replacement.goalId(),replacement.afterVersion(),
                        replacement.operationId(),null,null));
                assertThat(undo.goalId()).isNotEqualTo(first.goalId()).isNotEqualTo(replacement.goalId());
                assertThat(jdbc.queryForList("SELECT name FROM goals WHERE user_id=? AND is_primary AND status='ACTIVE'",String.class,owner))
                        .containsExactly("Двигаться регулярно");
                assertThat(jdbc.queryForObject("SELECT count(*) FROM goal_primary_periods WHERE user_id=? AND valid_until IS NULL",
                        Long.class,owner)).isEqualTo(1);
                var lifecycle=new ExperimentUserDataLifecycleParticipant(jdbc);
                assertThat((List<?>)lifecycle.exportData(owner).values().get("primaryGoalPeriods")).hasSize(3);
                lifecycle.deleteData(owner);
                assertThat(lifecycle.exportData(owner).values().values()).allSatisfy(rows->assertThat((List<?>)rows).isEmpty());
            } finally { jdbc.update("DELETE FROM users WHERE id=?",owner); }
        }
    }
}

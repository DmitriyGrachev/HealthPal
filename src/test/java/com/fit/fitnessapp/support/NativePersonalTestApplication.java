package com.fit.fitnessapp.support;
import com.fit.fitnessapp.auth.adapter.out.persistence.OwnerContextJdbcAdapter;
import com.fit.fitnessapp.knowledge.adapter.in.web.*;
import com.fit.fitnessapp.knowledge.adapter.out.persistence.*;
import com.fit.fitnessapp.knowledge.application.service.*;
import com.fit.fitnessapp.experiment.adapter.in.web.PersonalGoalController;
import com.fit.fitnessapp.experiment.adapter.in.web.PersonalGoalExceptionHandler;
import com.fit.fitnessapp.experiment.adapter.out.persistence.*;
import com.fit.fitnessapp.experiment.application.service.PersonalGoalService;
import com.fit.fitnessapp.nutrition.adapter.out.persistence.LegacyProfileJdbcAdapter;
import org.springframework.context.annotation.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
@Configuration(proxyBeanMethods=false) @org.springframework.boot.test.context.TestComponent
@Import({NativeAuthTestApplication.class,NativeConversationConfiguration.class,NativeQuestionConfiguration.class,NativeExportConfiguration.class,OwnerContextJdbcAdapter.class,PersonalContextEntryJdbcAdapter.class,
        PersonalContextEntryService.class,PersonalContextReader.class,PersonalFactQueryService.class,
        PersonalContextController.class,PersonalFactController.class,PersonalFactExceptionHandler.class,
        PersonalGoalController.class,PersonalGoalExceptionHandler.class,PersonalGoalService.class,
        ExperimentJdbcRepositoryAdapter.class,PersonalGoalJdbcAdapter.class,LegacyProfileJdbcAdapter.class})
public class NativePersonalTestApplication {
    public static Map<String,Object> properties() throws Exception {
        NativePersonalTestDatabase.prepare();
        var values=new HashMap<String,Object>();
        values.put("spring.datasource.url",System.getenv("HEALTHPAL_CONTEXT_TEST_PG_URL"));
        values.put("spring.datasource.username",System.getenv("HEALTHPAL_TEST_PG_USER"));
        values.put("spring.datasource.password",System.getenv("HEALTHPAL_TEST_PG_PASSWORD"));
        values.put("spring.flyway.enabled",false);
        values.put("spring.jpa.hibernate.ddl-auto","validate");
        values.put("fitness.app.secret","AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        values.put("fitness.app.auth-rate-limit.capacity",200);
        values.put("spring.main.banner-mode","off");
        return values;
    }
    public static void main(String[] args)throws Exception {
        var properties=properties();
        if(Arrays.asList(args).contains("--reset-fixture")) {
            var jdbc=new JdbcTemplate(NativePersonalTestDatabase.prepare());
            jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");
            jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        }
        properties.put("server.port",System.getenv().getOrDefault("HEALTHPAL_TEST_HTTP_PORT","18081"));
        properties.put("app.jobs.worker.enabled",true);
        new SpringApplicationBuilder(NativePersonalTestApplication.class).profiles("local")
            .run(properties.entrySet().stream().map(e->"--"+e.getKey()+"="+e.getValue()).toArray(String[]::new));
    }
}

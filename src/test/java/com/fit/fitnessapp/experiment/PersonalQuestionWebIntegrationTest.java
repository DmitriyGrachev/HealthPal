package com.fit.fitnessapp.experiment;
import com.fit.fitnessapp.support.NativePersonalTestApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(classes=NativePersonalTestApplication.class,properties="app.jobs.worker.enabled=false")
@AutoConfigureMockMvc @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class PersonalQuestionWebIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {
        NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired ObjectMapper json;
    @Test void ownerCommandsRequireCsrfAndStrictFieldsAndPreserveDecisionHistory()throws Exception {
        jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        try {
            mvc.perform(get("/web-api/questions")).andExpect(status().isUnauthorized());
            var csrf=mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session=(MockHttpSession)csrf.getRequest().getSession();
            var token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content(json.writeValueAsString(Map.of("mode","CREATE","username","question_owner","password","Example123!","email","question@example.invalid","timeZone","UTC"))))
                .andExpect(status().isCreated());
            csrf=mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn();
            token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            var request=new LinkedHashMap<String,Object>(Map.of("commandId",UUID.randomUUID(),"title","Режим тренировок","problemStatement","Как выбрать время?","references",List.of()));
            String body=json.writeValueAsString(request);
            mvc.perform(post("/web-api/questions").session(session).contentType("application/json").content(body)).andExpect(status().isForbidden());
            request.put("owner",42);
            mvc.perform(post("/web-api/questions").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(json.writeValueAsString(request))).andExpect(status().isBadRequest());
            var created=mvc.perform(post("/web-api/questions").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andReturn();
            var receipt=json.readTree(created.getResponse().getContentAsString());
            long id=receipt.path("questionId").asLong(), version=receipt.path("afterVersion").asLong();
            String decision=json.writeValueAsString(Map.of("commandId",UUID.randomUUID(),"expectedQuestionVersion",version,"actionKind","NO_CHANGE","decisionDate","2026-01-01"));
            var decided=mvc.perform(post("/web-api/questions/"+id+"/decisions").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(decision))
                .andExpect(status().isCreated()).andReturn();
            long decisionId=json.readTree(decided.getResponse().getContentAsString()).path("decisionId").asLong();
            mvc.perform(post("/web-api/questions").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.afterVersion").value(version));
            mvc.perform(get("/web-api/questions/"+id).session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.decisions[0].decision.id").value(decisionId)).andExpect(jsonPath("$.question.currentDecision.actionKind").value("NO_CHANGE"));
            Long stranger=jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES('question_stranger','qstranger@example.invalid','unused') RETURNING id",Long.class);
            Long foreign=jdbc.queryForObject("INSERT INTO investigations(user_id,title,problem_statement,status,aggregate_version,created_at,updated_at) VALUES(?,'Foreign','Private','OPEN',0,NOW(),NOW()) RETURNING id",Long.class,stranger);
            mvc.perform(get("/web-api/questions/"+foreign).session(session)).andExpect(status().isNotFound());
            var foreignDecision=(tools.jackson.databind.node.ObjectNode)json.readTree(decision);
            foreignDecision.put("commandId",UUID.randomUUID().toString());
            mvc.perform(post("/web-api/questions/"+foreign+"/decisions").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(foreignDecision.toString()))
                .andExpect(status().isNotFound());
            mvc.perform(post("/web-api/questions/"+id+"/resolve").session(session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content(json.writeValueAsString(Map.of("commandId",UUID.randomUUID(),"expectedVersion",version))))
                .andExpect(status().isConflict());
        } finally {jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");}
    }
}

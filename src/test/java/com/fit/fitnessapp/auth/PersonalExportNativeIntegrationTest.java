package com.fit.fitnessapp.auth;

import com.fit.fitnessapp.ai.application.port.in.ConversationUseCase;
import com.fit.fitnessapp.ai.domain.conversation.ChatContextScope;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase;
import com.fit.fitnessapp.support.NativePersonalTestApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=NativePersonalTestApplication.class,properties="app.jobs.worker.enabled=false")
@AutoConfigureMockMvc @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class PersonalExportNativeIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {
        NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired ObjectMapper json;
    @Autowired PersonalContextCommandUseCase facts; @Autowired PersonalQuestionUseCase questions;
    @Autowired QuestionDecisionUseCase decisions; @Autowired QuestionReviewUseCase reviews;
    @Autowired ConversationUseCase conversations;

    @Test void exportIsPrivateCompleteAndRespectsForgettingAndIndependentChoices() throws Exception {
        jdbc.update("DELETE FROM local_installation"); jdbc.update("DELETE FROM users");
        jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        try {
            mvc.perform(get("/web-api/export")).andExpect(status().isUnauthorized());
            var csrf=mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session=(MockHttpSession)csrf.getRequest().getSession();
            var token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content("""
                    {"mode":"CREATE","username":"export_owner","password":"Example123!","email":"export@example.invalid","timeZone":"UTC"}
                    """)).andExpect(status().isCreated());
            Long owner=jdbc.queryForObject("SELECT owner_user_id FROM local_installation WHERE id=1",Long.class);
            UUID epoch=jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?",UUID.class,owner);
            jdbc.update("INSERT INTO users(username,email,password) VALUES('stranger','stranger@example.invalid','never-export-password')");
            var fact=facts.execute(owner,new PersonalContextCommandUseCase.Command(UUID.randomUUID(),PersonalContextCommandUseCase.Action.CREATE,
                null,0,null,null,"schedule.training","Private morning routine",LocalDate.now(ZoneOffset.UTC),null,"UTC",null,false));
            var chat=conversations.create(owner,epoch,UUID.randomUUID());
            conversations.submit(owner,epoch,chat.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Private chat question",ChatContextScope.now()));
            var question=questions.execute(owner,epoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,
                null,0,"My independent question","My question details",List.of(),chat.id()));
            var decision=decisions.execute(owner,epoch,new QuestionDecisionUseCase.Command(UUID.randomUUID(),question.questionId(),0,null,
                "ACTION","My independent choice","My reason",LocalDate.now(ZoneOffset.UTC),List.of()));
            reviews.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.SCHEDULE,
                question.questionId(),1,null,null,decision.decisionId(),LocalDate.now(ZoneOffset.UTC).plusDays(2),LocalTime.of(9,0),"UTC",null,null));

            mvc.perform(get("/web-api/settings").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.capabilities.questions").value("AVAILABLE"))
                .andExpect(jsonPath("$.capabilities.reviews").value("AVAILABLE"))
                .andExpect(jsonPath("$.storage.database").value("healthpal_context_test"));
            String exported=mvc.perform(get("/web-api/export").session(session)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.containsString("attachment;")))
                .andExpect(jsonPath("$.manifestVersion").value(2)).andExpect(jsonPath("$.userId").value(owner))
                .andReturn().getResponse().getContentAsString();
            var modules=json.readTree(exported).path("modules");
            var byKey=new HashMap<String,tools.jackson.databind.JsonNode>();
            modules.forEach(module->byKey.put(module.path("moduleKey").asString(),module));
            assertThat(byKey.keySet()).contains("auth","knowledge","experiment","conversations");
            assertThat(byKey.get("auth").path("schemaVersion").asInt()).isEqualTo(2);
            assertThat(byKey.get("conversations").path("schemaVersion").asInt()).isEqualTo(2);
            assertThat(exported).contains("Private morning routine","Private chat question","My independent choice","questionReviews","personalOperations","time_zone","UTC")
                .doesNotContain("stranger@example.invalid","never-export-password","Example123!","fitness.app.secret","token-encryption","PGConnection","PGStatement");
            assertThat(byKey.get("conversations").path("data").path("chatTurns").get(0).path("history_turn_ids").isArray()).isTrue();

            conversations.delete(owner,epoch,chat.id());
            String afterChat=mvc.perform(get("/web-api/export").session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(afterChat).doesNotContain("Private chat question").contains("Private morning routine","My independent choice","SCHEDULED");
            facts.execute(owner,new PersonalContextCommandUseCase.Command(UUID.randomUUID(),PersonalContextCommandUseCase.Action.FORGET,
                fact.entryId(),1,null,null,null,null,null,null,null,null,false));
            String afterForget=mvc.perform(get("/web-api/export").session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(afterForget).doesNotContain("Private morning routine").contains("My independent choice","questionReviews");
        } finally {
            jdbc.update("DELETE FROM local_installation"); jdbc.update("DELETE FROM users"); jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        }
    }
}

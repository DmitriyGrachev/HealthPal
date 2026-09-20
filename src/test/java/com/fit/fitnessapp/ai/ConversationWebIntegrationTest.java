package com.fit.fitnessapp.ai;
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
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(classes=NativePersonalTestApplication.class) @AutoConfigureMockMvc @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class ConversationWebIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {
        NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));
    }
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired ObjectMapper json;
    @Test void chatRequiresOwnerAndCsrfAndDoesNotResolveForeignResources()throws Exception {
        jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        try {
            mvc.perform(get("/web-api/conversations")).andExpect(status().isUnauthorized());
            var csrf=mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session=(MockHttpSession)csrf.getRequest().getSession();
            var token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content("{\"mode\":\"CREATE\",\"username\":\"web_chat_owner\",\"password\":\"Example123!\",\"email\":\"webchat@example.invalid\",\"timeZone\":\"UTC\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.owner.lifecycleEpoch").isString());
            csrf=mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn();
            token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            UUID conversation=UUID.randomUUID();String body="{\"id\":\""+conversation+"\"}";
            mvc.perform(post("/web-api/conversations").session(session).contentType("application/json").content(body)).andExpect(status().isForbidden());
            mvc.perform(post("/web-api/conversations").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(conversation.toString()));
            mvc.perform(get("/web-api/conversations/"+conversation+"/turns").session(session)).andExpect(status().isOk());
            UUID foreign=UUID.randomUUID();
            Long stranger=jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES('chat_stranger','stranger@example.invalid','unused') RETURNING id",Long.class);
            jdbc.update("INSERT INTO ai_conversation(id,user_id,lifecycle_epoch,created_at,updated_at) SELECT ?,id,lifecycle_epoch,NOW(),NOW() FROM users WHERE id=?",foreign,stranger);
            mvc.perform(get("/web-api/conversations/"+foreign+"/turns").session(session)).andExpect(status().isNotFound());
            String continuation="{\"clientRequestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":0,\"kind\":\"CONFIRM\"}";
            String resume="/web-api/conversations/"+foreign+"/turns/"+UUID.randomUUID()+"/continue";
            mvc.perform(post(resume).session(session).contentType("application/json").content(continuation)).andExpect(status().isForbidden());
            mvc.perform(post(resume).session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(continuation)).andExpect(status().isNotFound());
            mvc.perform(post("/web-api/conversations/"+foreign+"/operations/"+UUID.randomUUID()+"/undo").session(session).header("X-CSRF-TOKEN",token)
                    .contentType("application/json").content("{\"clientRequestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/conversations/"+conversation+"/turns/"+UUID.randomUUID()+"/sources/F1").session(session)).andExpect(status().isNotFound());
        } finally {jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");}
    }
}

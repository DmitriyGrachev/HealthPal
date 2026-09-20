package com.fit.fitnessapp.knowledge;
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
class PersonalContextWebIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {
        NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));
    }
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired ObjectMapper json;
    @Autowired com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase commands;
    @Test void personalRoutesRequireOwnerSessionAndCsrf() throws Exception {
        jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        try {
            mvc.perform(get("/web-api/context")).andExpect(status().isUnauthorized());
            var csrf=mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session=(MockHttpSession)csrf.getRequest().getSession();
            var token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content("""
                  {"mode":"CREATE","username":"context_owner","password":"Example123!","email":"context@example.invalid","timeZone":"UTC"}
                  """)).andExpect(status().isCreated());
            csrf=mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn();
            token=json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            UUID command=UUID.randomUUID();
            String body="{\"commandId\":\""+command+"\",\"key\":\"schedule.training\",\"value\":\"Днём\",\"fromDate\":\"2026-01-01\",\"timeZone\":\"UTC\"}";
            mvc.perform(post("/web-api/facts").session(session).contentType("application/json").content(body)).andExpect(status().isForbidden());
            mvc.perform(post("/web-api/facts").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.afterVersion").value(1));
            mvc.perform(get("/web-api/context").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.facts[0].value").value("Днём"));
            mvc.perform(get("/web-api/facts/"+UUID.randomUUID()).session(session)).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/fact-commands/"+UUID.randomUUID()).session(session)).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/fact-commands/"+command)).andExpect(status().isUnauthorized());
            Long stranger=jdbc.queryForObject("INSERT INTO users(username,email,password,time_zone) VALUES('other_owner','other@example.invalid','unused','UTC') RETURNING id",Long.class);
            UUID foreignCommand=UUID.randomUUID();
            var foreign=commands.execute(stranger,new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(
                    foreignCommand,com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,
                    null,0,null,null,"context.other","Private other owner",java.time.LocalDate.parse("2026-01-01"),null,"UTC",null,false));
            mvc.perform(get("/web-api/facts/"+foreign.entryId()).session(session)).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/fact-commands/"+foreignCommand).session(session)).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/facts").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        } finally {jdbc.update("DELETE FROM local_installation");jdbc.update("DELETE FROM users");jdbc.update("INSERT INTO local_installation(id) VALUES(1)");}
    }
}
